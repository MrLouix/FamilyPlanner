package com.familyplanner.data.repository

import com.familyplanner.data.google.ApiCallExecutor
import com.familyplanner.data.google.ApiResult
import com.familyplanner.data.google.ErrorKind
import com.familyplanner.data.google.EventMapper
import com.familyplanner.data.google.map
import com.familyplanner.data.model.AclEntry
import com.familyplanner.data.model.AppEvent
import com.familyplanner.data.model.CalendarListItem
import com.familyplanner.data.model.CalendarRole
import com.familyplanner.data.model.Holiday
import com.familyplanner.data.model.HolidaySource
import com.google.api.client.util.DateTime
import com.google.api.services.calendar.Calendar
import com.google.api.services.calendar.model.AclRule
import com.google.api.services.calendar.model.CalendarListEntry
import com.google.api.services.calendar.model.Event
import dagger.Lazy
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import javax.inject.Inject
import javax.inject.Singleton
import com.google.api.services.calendar.model.Calendar as GoogleCalendar

@Singleton
class GoogleCalendarRepositoryImpl @Inject constructor(
    private val serviceProvider: Lazy<Calendar>,
    private val executor: ApiCallExecutor
) : GoogleCalendarRepository {

    /** Client construit au premier appel, sur le thread IO de [ApiCallExecutor]. */
    private val service: Calendar get() = serviceProvider.get()

    // -----------------------------------------------------------------------------------------
    // Agendas
    // -----------------------------------------------------------------------------------------

    override suspend fun createCalendar(name: String, description: String): ApiResult<String> =
        executor.execute("calendars.insert") {
            val calendar = GoogleCalendar()
                .setSummary(name)
                .setDescription(description)
                .setTimeZone(ZoneId.systemDefault().id)
            service.calendars().insert(calendar).execute().id
        }

    override suspend fun renameCalendar(googleCalendarId: String, newName: String): ApiResult<Unit> =
        executor.execute("calendars.patch") {
            service.calendars().patch(googleCalendarId, GoogleCalendar().setSummary(newName)).execute()
            Unit
        }

    override suspend fun deleteCalendar(googleCalendarId: String): ApiResult<Unit> =
        executor.execute("calendars.delete") {
            service.calendars().delete(googleCalendarId).execute()
            Unit
        }.ignoreNotFound()

    override suspend fun listMyCalendars(): ApiResult<List<CalendarListItem>> {
        val items = mutableListOf<CalendarListItem>()
        var pageToken: String? = null
        do {
            val page = executor.execute("calendarList.list") {
                service.calendarList().list()
                    .setShowHidden(true)
                    .setMaxResults(250)
                    .setPageToken(pageToken)
                    .execute()
            }
            if (page !is ApiResult.Ok) return page as ApiResult.Err
            page.value.items.orEmpty().mapTo(items) { it.toItem() }
            pageToken = page.value.nextPageToken
        } while (pageToken != null)
        return ApiResult.Ok(items)
    }

    override suspend fun subscribe(googleCalendarId: String, color: String?, hidden: Boolean): ApiResult<CalendarListItem> {
        fun entry() = CalendarListEntry().setId(googleCalendarId).setHidden(hidden).apply {
            if (color != null) {
                backgroundColor = color
                foregroundColor = "#000000"
            }
        }
        val inserted = executor.execute("calendarList.insert") {
            service.calendarList().insert(entry()).setColorRgbFormat(color != null).execute().toItem()
        }
        // Déjà dans la liste : on met seulement à jour la couleur et la visibilité.
        if (inserted is ApiResult.Err && inserted.error.kind == ErrorKind.CONFLICT) {
            return executor.execute("calendarList.patch") {
                service.calendarList().patch(googleCalendarId, entry()).setColorRgbFormat(color != null)
                    .execute().toItem()
            }
        }
        return inserted
    }

    private fun CalendarListEntry.toItem() = CalendarListItem(
        googleCalendarId = id,
        summary = summaryOverride ?: summary.orEmpty(),
        description = description.orEmpty(),
        role = CalendarRole.fromGoogle(accessRole),
        hidden = hidden == true,
        backgroundColor = backgroundColor,
        ownerEmail = dataOwner?.lowercase()
    )

    // -----------------------------------------------------------------------------------------
    // Saisies du jour
    // -----------------------------------------------------------------------------------------

    /**
     * Liste paginée des événements de l'application. La plage Google est élargie d'un jour de
     * chaque côté, puis on filtre sur la date lue dans `start.date` : les bornes d'une requête
     * Google sont des instants, alors qu'une saisie est une date (B27).
     */
    private suspend fun listAppEvents(
        googleCalendarId: String,
        entry: String,
        from: LocalDate?,
        toExclusive: LocalDate?,
        extraFilter: String? = null
    ): ApiResult<List<Event>> {
        val events = mutableListOf<Event>()
        var pageToken: String? = null
        do {
            val page = executor.execute("events.list") {
                service.events().list(googleCalendarId)
                    .setPrivateExtendedProperty(listOfNotNull("${EventMapper.K_APP}=${EventMapper.APP}", "${EventMapper.K_ENTRY}=$entry", extraFilter))
                    .setMaxResults(2500)
                    .setPageToken(pageToken)
                    .apply {
                        if (from != null) timeMin = utcMidnight(from.minusDays(1))
                        if (toExclusive != null) timeMax = utcMidnight(toExclusive.plusDays(1))
                    }
                    .execute()
            }
            if (page !is ApiResult.Ok) return page as ApiResult.Err
            events += page.value.items.orEmpty()
            pageToken = page.value.nextPageToken
        } while (pageToken != null)
        return ApiResult.Ok(events)
    }

    private fun utcMidnight(date: LocalDate) =
        DateTime(date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())

    override suspend fun getEvents(googleCalendarId: String, from: LocalDate, toExclusive: LocalDate): ApiResult<List<AppEvent>> =
        listAppEvents(googleCalendarId, EventMapper.ENTRY_DAY, from, toExclusive).map { events ->
            events.mapNotNull { EventMapper.toAppEvent(googleCalendarId, it) }
                .filter { !it.date.isBefore(from) && it.date.isBefore(toExclusive) }
        }

    override suspend fun getDay(googleCalendarId: String, date: LocalDate): ApiResult<AppEvent?> =
        getEvents(googleCalendarId, date, date.plusDays(1)).map { EventMapper.dedupeByDate(it)[date] }

    /**
     * Algorithme d'enregistrement d'un jour (§4.2) :
     * 1. saisie existante → `PATCH` avec `If-Match` ; 412 → conflit ;
     * 2. sinon `INSERT` avec l'ID `fp<yyyyMMdd>` ;
     * 3. 409 → `GET` de cet ID : annulé → restauration ; même date → conflit ; autre date (déplacé
     *    à la main) → `INSERT` sans ID ;
     * 4. suppression des doublons éventuels.
     */
    override suspend fun saveDay(
        googleCalendarId: String, date: LocalDate, typeId: String, label: String,
        note: String, userId: String, existing: AppEvent?
    ): ApiResult<SaveOutcome> {
        val body = EventMapper.dayEvent(date, typeId, label, note, userId)

        val outcome: ApiResult<SaveOutcome> = if (existing != null) {
            patchWithEtag(googleCalendarId, existing.googleEventId, existing.etag, body.setStatus("confirmed"))
        } else {
            val id = EventMapper.dayEventId(date)
            val inserted = insertEvent(googleCalendarId, body.clone().setId(id))
            if (inserted is ApiResult.Err && inserted.error.kind == ErrorKind.CONFLICT) {
                resolveInsertConflict(googleCalendarId, id, date, body)
            } else inserted
        }

        if (outcome is ApiResult.Ok && outcome.value is SaveOutcome.Saved) {
            existing?.duplicateIds?.forEach { deleteEventById(googleCalendarId, it, etag = null) }
        }
        return outcome
    }

    private suspend fun insertEvent(googleCalendarId: String, event: Event): ApiResult<SaveOutcome> =
        executor.execute("events.insert") {
            service.events().insert(googleCalendarId, event).execute()
        }.toSaved(googleCalendarId)

    private suspend fun patchWithEtag(googleCalendarId: String, eventId: String, etag: String?, body: Event): ApiResult<SaveOutcome> {
        val patched = executor.execute("events.patch") {
            service.events().patch(googleCalendarId, eventId, body).apply {
                if (!etag.isNullOrEmpty()) requestHeaders.ifMatch = etag
            }.execute()
        }
        if (patched is ApiResult.Err && patched.error.kind == ErrorKind.PRECONDITION_FAILED) {
            return currentAsConflict(googleCalendarId, eventId, patched)
        }
        return patched.toSaved(googleCalendarId)
    }

    private suspend fun resolveInsertConflict(
        googleCalendarId: String, id: String, date: LocalDate, body: Event
    ): ApiResult<SaveOutcome> {
        val current = executor.execute("events.get") { service.events().get(googleCalendarId, id).execute() }
        if (current !is ApiResult.Ok) return current as ApiResult.Err
        val event = current.value
        return when {
            // a. saisie effacée auparavant : restauration
            event.status == "cancelled" ->
                patchWithEtag(googleCalendarId, id, event.etag, body.setStatus("confirmed"))
            // b. un autre membre vient de saisir ce jour
            EventMapper.readDate(event.start) == date ->
                EventMapper.toAppEvent(googleCalendarId, event)?.let { ApiResult.Ok(SaveOutcome.Conflict(it)) }
                    // Même ID et même date mais pas une saisie de l'app : on écrase.
                    ?: patchWithEtag(googleCalendarId, id, event.etag, body.setStatus("confirmed"))
            // c. événement déplacé à la main dans Google Agenda : nouvel ID généré par Google
            else -> insertEvent(googleCalendarId, body)
        }
    }

    private suspend fun currentAsConflict(googleCalendarId: String, eventId: String, original: ApiResult.Err): ApiResult<SaveOutcome> {
        val reloaded = executor.execute("events.get") { service.events().get(googleCalendarId, eventId).execute() }
        val current = (reloaded as? ApiResult.Ok)?.value?.let { EventMapper.toAppEvent(googleCalendarId, it) }
        return if (current != null) ApiResult.Ok(SaveOutcome.Conflict(current)) else original
    }

    private fun ApiResult<Event>.toSaved(googleCalendarId: String): ApiResult<SaveOutcome> = when (this) {
        is ApiResult.Err -> this
        is ApiResult.Ok -> EventMapper.toAppEvent(googleCalendarId, value)
            ?.let { ApiResult.Ok(SaveOutcome.Saved(it)) }
            ?: ApiResult.Err(com.familyplanner.data.google.ApiError(ErrorKind.UNKNOWN, detail = "réponse illisible"))
    }

    override suspend fun deleteDay(event: AppEvent): ApiResult<Unit> {
        val result = deleteEventById(event.googleCalendarId, event.googleEventId, event.etag)
        if (result is ApiResult.Ok) {
            event.duplicateIds.forEach { deleteEventById(event.googleCalendarId, it, etag = null) }
        }
        return result
    }

    private suspend fun deleteEventById(googleCalendarId: String, eventId: String, etag: String?): ApiResult<Unit> =
        executor.execute("events.delete") {
            service.events().delete(googleCalendarId, eventId).apply {
                if (!etag.isNullOrEmpty()) requestHeaders.ifMatch = etag
            }.execute()
            Unit
        }.ignoreNotFound()

    override suspend fun countEventsByType(googleCalendarIds: List<String>, typeId: String): ApiResult<Int> {
        var count = 0
        for (calendarId in googleCalendarIds) {
            val events = listAppEvents(calendarId, EventMapper.ENTRY_DAY, null, null, "typeId=$typeId")
            when {
                events is ApiResult.Ok -> count += events.value.count { it.status != "cancelled" }
                // Un agenda supprimé ailleurs ne contient plus de saisie.
                (events as ApiResult.Err).error.kind == ErrorKind.NOT_FOUND -> Unit
                else -> return events
            }
        }
        return ApiResult.Ok(count)
    }

    override suspend fun findEventsByType(googleCalendarId: String, typeId: String, from: LocalDate): ApiResult<List<AppEvent>> =
        listAppEvents(googleCalendarId, EventMapper.ENTRY_DAY, from, null, "typeId=$typeId").map { events ->
            events.mapNotNull { EventMapper.toAppEvent(googleCalendarId, it) }.filter { !it.date.isBefore(from) }
        }

    override suspend fun retitleDay(event: AppEvent, newLabel: String): ApiResult<Unit> =
        executor.execute("events.patch") {
            service.events().patch(event.googleCalendarId, event.googleEventId, Event().setSummary(newLabel)).execute()
            Unit
        }

    // -----------------------------------------------------------------------------------------
    // Jours fériés et congés collectifs
    // -----------------------------------------------------------------------------------------

    override suspend fun getHolidays(
        collectiveCalId: String, publicCalId: String?, from: LocalDate, toExclusive: LocalDate
    ): ApiResult<List<Holiday>> {
        val collective = listAppEvents(collectiveCalId, EventMapper.ENTRY_HOLIDAY, from, toExclusive)
        if (collective !is ApiResult.Ok) return collective as ApiResult.Err
        val holidays = collective.value.mapNotNull { EventMapper.toCollectiveHoliday(it) }.toMutableList()

        if (publicCalId != null) {
            val public = executor.execute("events.list public") {
                service.events().list(publicCalId)
                    .setTimeMin(utcMidnight(from.minusDays(1)))
                    .setTimeMax(utcMidnight(toExclusive.plusDays(1)))
                    .setSingleEvents(true)
                    .setMaxResults(2500)
                    .execute()
            }
            // L'agenda public est un complément : son échec ne doit pas faire échouer le mois.
            if (public is ApiResult.Ok) public.value.items.orEmpty().mapNotNullTo(holidays) { EventMapper.toPublicHoliday(it) }
        }
        return ApiResult.Ok(holidays.filter { !it.endInclusive.isBefore(from) && it.start.isBefore(toExclusive) })
    }

    override suspend fun saveCollectiveHoliday(collectiveCalId: String, holiday: Holiday): ApiResult<Unit> {
        val body = EventMapper.collectiveHolidayEvent(holiday)
        val id = holiday.googleEventId
        if (id == null && holiday.source == HolidaySource.SCHOOL) {
            // ID déterministe : réimporter une période ne crée jamais de doublon.
            val schoolId = EventMapper.schoolHolidayEventId(holiday)
            val inserted = executor.execute("holiday.insert") {
                service.events().insert(collectiveCalId, body.clone().setId(schoolId)).execute()
                Unit
            }
            if (inserted is ApiResult.Err && inserted.error.kind == ErrorKind.CONFLICT) {
                return executor.execute("holiday.patch") {
                    service.events().patch(collectiveCalId, schoolId, body.setStatus("confirmed")).execute()
                    Unit
                }
            }
            return inserted
        }
        return executor.execute("holiday.save") {
            if (id == null) service.events().insert(collectiveCalId, body).execute()
            else service.events().patch(collectiveCalId, id, body).execute()
            Unit
        }
    }

    override suspend fun deleteCollectiveHoliday(collectiveCalId: String, googleEventId: String): ApiResult<Unit> =
        deleteEventById(collectiveCalId, googleEventId, etag = null)

    // -----------------------------------------------------------------------------------------
    // Partages
    // -----------------------------------------------------------------------------------------

    override suspend fun listAcl(googleCalendarId: String): ApiResult<List<AclEntry>> =
        executor.execute("acl.list") {
            service.acl().list(googleCalendarId).execute().items.orEmpty()
        }.map { rules ->
            rules.mapNotNull { rule ->
                if (rule.scope?.type != "user") return@mapNotNull null
                val role = CalendarRole.fromGoogle(rule.role) ?: return@mapNotNull null
                AclEntry(rule.scope.value.lowercase(), role)
            }
        }

    override suspend fun setAcl(googleCalendarId: String, email: String, role: CalendarRole): ApiResult<Unit> =
        executor.execute("acl.insert") {
            val rule = AclRule()
                .setScope(AclRule.Scope().setType("user").setValue(email.lowercase()))
                .setRole(role.toGoogle())
            // Sur une règle existante, insert met à jour le rôle.
            service.acl().insert(googleCalendarId, rule).setSendNotifications(true).execute()
            Unit
        }

    override suspend fun removeAcl(googleCalendarId: String, email: String): ApiResult<Unit> =
        executor.execute("acl.delete") {
            service.acl().delete(googleCalendarId, "user:${email.lowercase()}").execute()
            Unit
        }.ignoreNotFound()

    private fun ApiResult<Unit>.ignoreNotFound(): ApiResult<Unit> =
        if (this is ApiResult.Err && error.kind == ErrorKind.NOT_FOUND) ApiResult.Ok(Unit) else this
}
