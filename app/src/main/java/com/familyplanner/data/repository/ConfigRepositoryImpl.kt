package com.familyplanner.data.repository

import com.familyplanner.data.google.ApiCallExecutor
import com.familyplanner.data.google.ApiError
import com.familyplanner.data.google.ApiResult
import com.familyplanner.data.google.ErrorKind
import com.familyplanner.data.google.EventMapper
import com.familyplanner.data.google.flatMap
import com.familyplanner.data.google.map
import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.model.AppConfig
import com.familyplanner.data.model.AppUser
import com.familyplanner.data.model.CalendarListItem
import com.familyplanner.data.model.ConfigMeta
import com.familyplanner.data.model.EventType
import com.familyplanner.data.model.FamilyCandidate
import com.google.api.services.calendar.Calendar
import com.google.api.services.calendar.model.Event
import dagger.Lazy
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ConfigRepositoryImpl @Inject constructor(
    private val serviceProvider: Lazy<Calendar>,
    private val executor: ApiCallExecutor,
    private val calendars: GoogleCalendarRepository
) : ConfigRepository {

    /** Client construit au premier appel, sur le thread IO de [ApiCallExecutor]. */
    private val service: Calendar get() = serviceProvider.get()

    override suspend fun discoverFamilies(): ApiResult<List<FamilyCandidate>> =
        calendars.listMyCalendars().map { items ->
            items.filter { EventMapper.CONFIG_MARKER in it.description }.map { it.toCandidate() }
        }

    override suspend fun joinWithCode(code: String): ApiResult<FamilyCandidate> {
        val id = code.trim()
        if (id.isEmpty()) return ApiResult.Err(ApiError(ErrorKind.NOT_FOUND))
        return calendars.subscribe(id, color = null, hidden = true).flatMap { item ->
            if (EventMapper.CONFIG_MARKER in item.description) ApiResult.Ok(item.toCandidate())
            else ApiResult.Err(ApiError(ErrorKind.NOT_FOUND, detail = "pas un agenda de configuration"))
        }
    }

    private fun CalendarListItem.toCandidate() = FamilyCandidate(
        configCalendarId = googleCalendarId,
        familyName = familyNameFromTitle(summary),
        role = role,
        ownerEmail = ownerEmail
    )

    override suspend fun createInfrastructure(
        familyName: String, admin: AppUser, existingConfigCalendarId: String?,
        onConfigCalendarCreated: suspend (String) -> Unit
    ): ApiResult<String> {
        // 1. Agenda de configuration, avec le marqueur dans la description
        val configId = existingConfigCalendarId ?: run {
            val created = calendars.createCalendar(
                name = "FamilyPlanner – $familyName (config)",
                description = "Agenda technique de FamilyPlanner : ne pas modifier.\n${EventMapper.CONFIG_MARKER}"
            )
            if (created !is ApiResult.Ok) return created
            onConfigCalendarCreated(created.value)
            created.value
        }
        // Masqué dans Google Agenda (échec sans conséquence)
        calendars.subscribe(configId, color = null, hidden = true)

        // 2. META et agenda des congés collectifs
        val existingMeta = getConfigEvent(configId, EventMapper.META_EVENT_ID)
        if (existingMeta !is ApiResult.Ok) return existingMeta as ApiResult.Err
        val meta = existingMeta.value?.let { EventMapper.parseConfig(listOf(it)).meta }
        if (meta == null) {
            val holidaysId = findOrCreateHolidaysCalendar(configId, familyName)
            if (holidaysId !is ApiResult.Ok) return holidaysId as ApiResult.Err
            val saved = saveMeta(
                configId,
                ConfigMeta(
                    familyName = familyName,
                    holidaysCalId = holidaysId.value,
                    publicHolidaysCalId = EventMapper.DEFAULT_PUBLIC_HOLIDAYS_CAL_ID,
                    setupCompleted = false
                )
            )
            if (saved !is ApiResult.Ok) return saved as ApiResult.Err
        }

        // 3. USER_DEF de l'admin, s'il n'existe pas déjà (même adresse e-mail)
        val config = loadConfig(configId)
        if (config !is ApiResult.Ok) return config as ApiResult.Err
        if (config.value.userByEmail(admin.googleEmail) == null) {
            val saved = saveUser(configId, admin)
            if (saved !is ApiResult.Ok) return saved as ApiResult.Err
        }
        return ApiResult.Ok(configId)
    }

    /** Le marqueur contient l'ID de l'agenda de config : une reprise retrouve l'agenda déjà créé. */
    private suspend fun findOrCreateHolidaysCalendar(configId: String, familyName: String): ApiResult<String> {
        val marker = "${EventMapper.HOLIDAYS_MARKER} config=$configId"
        val list = calendars.listMyCalendars()
        if (list !is ApiResult.Ok) return list as ApiResult.Err
        list.value.firstOrNull { marker in it.description }?.let { return ApiResult.Ok(it.googleCalendarId) }
        return calendars.createCalendar(
            name = "FamilyPlanner – $familyName (congés collectifs)",
            description = "Congés collectifs de la famille, gérés par FamilyPlanner.\n$marker"
        )
    }

    override suspend fun loadConfig(configCalendarId: String): ApiResult<AppConfig> {
        val events = mutableListOf<Event>()
        var pageToken: String? = null
        do {
            val page = executor.execute("config events.list") {
                service.events().list(configCalendarId)
                    .setPrivateExtendedProperty(listOf("${EventMapper.K_APP}=${EventMapper.APP}"))
                    .setMaxResults(2500)
                    .setPageToken(pageToken)
                    .execute()
            }
            if (page !is ApiResult.Ok) return page as ApiResult.Err
            events += page.value.items.orEmpty()
            pageToken = page.value.nextPageToken
        } while (pageToken != null)

        val parsed = EventMapper.parseConfig(events)
        val meta = parsed.meta
            ?: return ApiResult.Err(ApiError(ErrorKind.NOT_FOUND, detail = ConfigRepository.META_MISSING))
        return ApiResult.Ok(AppConfig(configCalendarId, meta, parsed.users, parsed.calendars, parsed.eventTypes))
    }

    private suspend fun getConfigEvent(configId: String, eventId: String): ApiResult<Event?> {
        val result = executor.execute("config events.get") { service.events().get(configId, eventId).execute() }
        return when {
            result is ApiResult.Ok -> ApiResult.Ok(result.value.takeIf { it.status != "cancelled" })
            (result as ApiResult.Err).error.kind == ErrorKind.NOT_FOUND -> ApiResult.Ok(null)
            else -> result
        }
    }

    /**
     * Enregistrement d'une entrée par son ID déterministe : `INSERT`, puis `PATCH` si l'ID existe
     * déjà (entrée à mettre à jour, ou entrée supprimée à restaurer). Jamais de suppression puis
     * réinsertion (B07).
     */
    private suspend fun upsert(configId: String, eventId: String, body: Event): ApiResult<Unit> {
        val inserted = executor.execute("config events.insert") {
            service.events().insert(configId, body.clone().setId(eventId)).execute()
            Unit
        }
        if (inserted is ApiResult.Err && inserted.error.kind == ErrorKind.CONFLICT) {
            return executor.execute("config events.patch") {
                service.events().patch(configId, eventId, body.setStatus("confirmed")).execute()
                Unit
            }
        }
        return inserted
    }

    private suspend fun deleteEntry(configId: String, eventId: String): ApiResult<Unit> {
        val result = executor.execute("config events.delete") {
            service.events().delete(configId, eventId).execute()
            Unit
        }
        return if (result is ApiResult.Err && result.error.kind == ErrorKind.NOT_FOUND) ApiResult.Ok(Unit) else result
    }

    override suspend fun saveMeta(configCalendarId: String, meta: ConfigMeta) =
        upsert(configCalendarId, EventMapper.META_EVENT_ID, EventMapper.metaEvent(meta))

    override suspend fun saveUser(configCalendarId: String, user: AppUser) =
        upsert(configCalendarId, EventMapper.userEventId(user.userId),
            EventMapper.userEvent(user.copy(googleEmail = user.googleEmail.trim().lowercase())))

    override suspend fun deleteUser(configCalendarId: String, userId: String) =
        deleteEntry(configCalendarId, EventMapper.userEventId(userId))

    override suspend fun saveCalendarDef(configCalendarId: String, calendar: AppCalendar) =
        upsert(configCalendarId, EventMapper.calendarDefEventId(calendar.googleCalendarId), EventMapper.calendarDefEvent(calendar))

    override suspend fun deleteCalendarDef(configCalendarId: String, googleCalendarId: String) =
        deleteEntry(configCalendarId, EventMapper.calendarDefEventId(googleCalendarId))

    override suspend fun saveEventType(configCalendarId: String, eventType: EventType) =
        upsert(configCalendarId, EventMapper.typeEventId(eventType.typeId), EventMapper.eventTypeEvent(eventType))

    override suspend fun deleteEventType(configCalendarId: String, typeId: String) =
        deleteEntry(configCalendarId, EventMapper.typeEventId(typeId))

    companion object {
        private val TITLE_REGEX = Regex("^FamilyPlanner – (.*) \\(config\\)$")

        fun familyNameFromTitle(title: String): String =
            TITLE_REGEX.find(title)?.groupValues?.get(1) ?: title
    }
}
