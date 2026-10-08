package com.familyplanner.testing

import com.familyplanner.data.google.ApiError
import com.familyplanner.data.google.ApiResult
import com.familyplanner.data.google.ErrorKind
import com.familyplanner.data.google.EventMapper
import com.familyplanner.data.model.AclEntry
import com.familyplanner.data.model.AppEvent
import com.familyplanner.data.model.CalendarListItem
import com.familyplanner.data.model.CalendarRole
import com.familyplanner.data.model.Holiday
import com.familyplanner.data.repository.GoogleCalendarRepository
import com.familyplanner.data.repository.SaveOutcome
import java.time.Instant
import java.time.LocalDate

/**
 * Google Calendar en mémoire : une saisie par (calendrier, ID), avec etag. Reproduit les règles
 * utiles aux tests : ID déterministe, If-Match, erreurs injectées.
 */
class FakeCalendarRepository : GoogleCalendarRepository {

    /** googleCalendarId → (eventId → saisie). */
    val events = mutableMapOf<String, MutableMap<String, AppEvent>>()
    val holidays = mutableListOf<Holiday>()
    /** Erreur renvoyée par toute lecture de ce calendrier. */
    val failingCalendars = mutableMapOf<String, ErrorKind>()
    /** Erreur renvoyée par l'écriture de ces dates. */
    val failingDates = mutableMapOf<LocalDate, ErrorKind>()
    var saveCalls = 0
    private var etagCounter = 0

    fun put(event: AppEvent) {
        events.getOrPut(event.googleCalendarId) { mutableMapOf() }[event.googleEventId] = event
    }

    fun day(calendarId: String, date: LocalDate): List<AppEvent> =
        events[calendarId].orEmpty().values.filter { it.date == date }

    private fun err(kind: ErrorKind) = ApiResult.Err(ApiError(kind))

    override suspend fun getEvents(googleCalendarId: String, from: LocalDate, toExclusive: LocalDate): ApiResult<List<AppEvent>> {
        failingCalendars[googleCalendarId]?.let { return err(it) }
        return ApiResult.Ok(events[googleCalendarId].orEmpty().values.filter { !it.date.isBefore(from) && it.date.isBefore(toExclusive) })
    }

    override suspend fun getDay(googleCalendarId: String, date: LocalDate): ApiResult<AppEvent?> =
        ApiResult.Ok(EventMapper.dedupeByDate(day(googleCalendarId, date))[date])

    override suspend fun saveDay(
        googleCalendarId: String, date: LocalDate, typeId: String, label: String,
        note: String, userId: String, existing: AppEvent?
    ): ApiResult<SaveOutcome> {
        saveCalls++
        failingDates[date]?.let { return err(it) }
        val calendar = events.getOrPut(googleCalendarId) { mutableMapOf() }
        val id = existing?.googleEventId ?: EventMapper.dayEventId(date)
        val current = calendar[id]
        if (existing == null && current != null) return ApiResult.Ok(SaveOutcome.Conflict(current))
        if (existing != null && current != null && current.etag != existing.etag) return ApiResult.Ok(SaveOutcome.Conflict(current))
        val saved = AppEvent(id, googleCalendarId, date, typeId, note, userId, Instant.now(), "e${++etagCounter}")
        calendar[id] = saved
        existing?.duplicateIds?.forEach { calendar.remove(it) }
        return ApiResult.Ok(SaveOutcome.Saved(saved))
    }

    override suspend fun deleteDay(event: AppEvent): ApiResult<Unit> {
        failingDates[event.date]?.let { return err(it) }
        val current = events[event.googleCalendarId]?.get(event.googleEventId) ?: return ApiResult.Ok(Unit)
        if (current.etag != event.etag) return err(ErrorKind.PRECONDITION_FAILED)
        events[event.googleCalendarId]?.remove(event.googleEventId)
        return ApiResult.Ok(Unit)
    }

    override suspend fun getHolidays(collectiveCalId: String, publicCalId: String?, from: LocalDate, toExclusive: LocalDate) =
        ApiResult.Ok(holidays.filter { !it.endInclusive.isBefore(from) && it.start.isBefore(toExclusive) })

    override suspend fun countEventsByType(googleCalendarIds: List<String>, typeId: String) =
        ApiResult.Ok(googleCalendarIds.sumOf { id -> events[id].orEmpty().values.count { it.typeId == typeId } })

    override suspend fun findEventsByType(googleCalendarId: String, typeId: String, from: LocalDate) =
        ApiResult.Ok(events[googleCalendarId].orEmpty().values.filter { it.typeId == typeId && !it.date.isBefore(from) })

    override suspend fun retitleDay(event: AppEvent, newLabel: String): ApiResult<Unit> {
        failingDates[event.date]?.let { return err(it) }
        return ApiResult.Ok(Unit)
    }

    // Non utilisés par les tests
    override suspend fun createCalendar(name: String, description: String): ApiResult<String> = TODO()
    override suspend fun renameCalendar(googleCalendarId: String, newName: String): ApiResult<Unit> = TODO()
    override suspend fun deleteCalendar(googleCalendarId: String): ApiResult<Unit> = TODO()
    /** Agendas visibles et propriétaire de leurs données (`dataOwner`). */
    val calendarOwners = mutableMapOf<String, String>()
    /** googleCalendarId → (e-mail → rôle). */
    val acl = mutableMapOf<String, MutableMap<String, CalendarRole>>()

    override suspend fun listMyCalendars(): ApiResult<List<CalendarListItem>> = ApiResult.Ok(
        calendarOwners.map { (id, owner) -> CalendarListItem(id, id, "", CalendarRole.OWNER, false, null, ownerEmail = owner) }
    )

    /** Comme Google : le droit du propriétaire des données ne peut être ni changé ni retiré. */
    override suspend fun setAcl(googleCalendarId: String, email: String, role: CalendarRole): ApiResult<Unit> {
        if (calendarOwners[googleCalendarId] == email) return err(ErrorKind.FORBIDDEN)
        acl.getOrPut(googleCalendarId) { mutableMapOf() }[email] = role
        return ApiResult.Ok(Unit)
    }

    override suspend fun removeAcl(googleCalendarId: String, email: String): ApiResult<Unit> {
        if (calendarOwners[googleCalendarId] == email) return err(ErrorKind.FORBIDDEN)
        acl[googleCalendarId]?.remove(email)
        return ApiResult.Ok(Unit)
    }
    override suspend fun subscribe(googleCalendarId: String, color: String?, hidden: Boolean): ApiResult<CalendarListItem> = TODO()
    override suspend fun saveCollectiveHoliday(collectiveCalId: String, holiday: Holiday): ApiResult<Unit> = TODO()
    override suspend fun deleteCollectiveHoliday(collectiveCalId: String, googleEventId: String): ApiResult<Unit> = TODO()
    override suspend fun listAcl(googleCalendarId: String): ApiResult<List<AclEntry>> =
        ApiResult.Ok(acl[googleCalendarId].orEmpty().map { (email, role) -> AclEntry(email, role) } +
            listOfNotNull(calendarOwners[googleCalendarId]?.let { AclEntry(it, CalendarRole.OWNER) }))
}
