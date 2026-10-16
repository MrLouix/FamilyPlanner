package com.familyplanner.ui.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.familyplanner.data.google.ApiResult
import com.familyplanner.data.google.EventMapper
import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.model.AppConfig
import com.familyplanner.data.model.AppUser
import com.familyplanner.data.model.CalendarRole
import com.familyplanner.data.model.Holiday
import com.familyplanner.data.model.HolidaySource
import com.familyplanner.data.repository.ConfigRepository
import com.familyplanner.data.repository.FamilyAdminService
import com.familyplanner.data.repository.GoogleCalendarRepository
import com.familyplanner.data.repository.MemberAccess
import com.familyplanner.data.session.SessionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject

data class AdminUiState(
    val members: List<MemberAccess>? = null,
    /** CALENDAR_DEF dont l'agenda Google est introuvable (§9.5). */
    val missingCalendars: Set<String> = emptySet(),
    val holidaysYear: Int = LocalDate.now().year,
    val holidays: List<Holiday>? = null,
    val busyMessage: String? = null,
    val error: String? = null,
    val info: String? = null
) {
    val busy: Boolean get() = busyMessage != null
    val adminCount: Int get() = members?.count { it.isAdmin } ?: 0
}

/**
 * Administration (§9.5) : membres et accès, calendriers, congés collectifs. Partagé par les
 * écrans d'administration : la config n'est rechargée qu'après une modification.
 */
@HiltViewModel
class AdminViewModel @Inject constructor(
    private val session: SessionManager,
    private val admin: FamilyAdminService,
    private val configRepository: ConfigRepository,
    private val calendars: GoogleCalendarRepository
) : ViewModel() {

    val config: StateFlow<AppConfig?> = session.config

    private val _state = MutableStateFlow(AdminUiState())
    val state: StateFlow<AdminUiState> = _state.asStateFlow()

    val myEmail: String get() = session.email.orEmpty()

    fun dismissMessages() = _state.update { it.copy(error = null, info = null) }

    /** Exécute une modification puis recharge la config, les droits et les membres. */
    private fun mutate(message: String, reloadMembers: Boolean = true, block: suspend (AppConfig) -> String?) =
        viewModelScope.launch {
            val config = config.value ?: return@launch
            _state.update { it.copy(busyMessage = message, error = null, info = null) }
            val error = block(config)
            session.reload()
            if (reloadMembers) fetchMembers()
            _state.update { it.copy(busyMessage = null, error = error) }
        }

    /** Tirer pour recharger (§10). */
    fun refresh() = viewModelScope.launch {
        _state.update { it.copy(busyMessage = "Rechargement…") }
        session.reload()
        fetchMembers()
        fetchMissingCalendars()
        _state.update { it.copy(busyMessage = null) }
    }

    // ------------------------------------------------------------------ Membres

    fun loadMembers() = viewModelScope.launch {
        if (_state.value.members == null) {
            _state.update { it.copy(busyMessage = "Lecture des partages…") }
            fetchMembers()
            _state.update { it.copy(busyMessage = null) }
        }
    }

    private suspend fun fetchMembers() {
        val config = config.value ?: return
        when (val result = admin.loadMemberAccess(config)) {
            is ApiResult.Ok -> _state.update { it.copy(members = result.value) }
            is ApiResult.Err -> _state.update { it.copy(error = result.error.userMessage) }
        }
    }

    fun saveMember(existing: AppUser?, name: String, email: String, isAdmin: Boolean, roles: Map<String, CalendarRole?>) =
        mutate(if (existing == null) "Invitation de $name…" else "Enregistrement de $name…") { config ->
            val user = existing?.copy(displayName = name) ?: AppUser(UUID.randomUUID().toString(), name, email)
            when (val result = admin.saveMember(config, user, isAdmin, roles)) {
                is ApiResult.Err -> result.error.userMessage
                is ApiResult.Ok -> {
                    val info = buildList {
                        if (existing == null) add("$name est invité(e). Envoyez-lui aussi le code d'invitation.")
                        if (!isAdmin && result.value.keptAsOwner.isNotEmpty()) add(keptOwnerMessage(name, result.value.keptAsOwner))
                    }
                    if (info.isNotEmpty()) _state.update { s -> s.copy(info = info.joinToString("\n")) }
                    result.value.failures.takeIf { it.isNotEmpty() }
                        ?.let { "Partages en échec : ${it.joinToString()}. Enregistrez à nouveau pour réessayer." }
                }
            }
        }

    fun removeMember(member: MemberAccess) = mutate("Retrait de ${member.user.displayName}…") { config ->
        admin.removeMember(config, member.user).errorOrNull()?.userMessage.also {
            if (it == null && member.ownedCalendars.isNotEmpty()) {
                val names = config.calendars.filter { c -> c.googleCalendarId in member.ownedCalendars }.map { c -> c.name }
                _state.update { s -> s.copy(info = keptOwnerMessage(member.user.displayName, names)) }
            }
        }
    }

    /** Explication affichée quand un créateur garde la main sur ses calendriers. */
    private fun keptOwnerMessage(name: String, calendars: List<String>): String {
        val list = calendars.joinToString { "« $it »" }
        return "$name reste propriétaire de $list : il l'a créé, et Google ne permet pas de retirer ce droit à son créateur. " +
            "Pour qu'il n'ait plus la main, supprimez ce calendrier et recréez-le depuis votre compte."
    }

    // ------------------------------------------------------------------ Calendriers

    fun loadMissingCalendars() = viewModelScope.launch { fetchMissingCalendars() }

    private suspend fun fetchMissingCalendars() {
        val config = config.value ?: return
        val list = calendars.listMyCalendars().getOrNull() ?: return
        val mine = list.map { it.googleCalendarId }.toSet()
        _state.update { it.copy(missingCalendars = config.calendars.map { c -> c.googleCalendarId }.filter { id -> id !in mine }.toSet()) }
    }

    fun createCalendar(name: String, color: String) = mutate("Création du calendrier…") { config ->
        val otherAdmins = admin.adminEmails(config).getOrNull().orEmpty() - myEmail
        when (val result = admin.createCalendar(config, name, color, otherAdmins.toList())) {
            is ApiResult.Ok -> null.also { _state.update { it.copy(info = "Calendrier créé. Réglez les accès des membres dans « Membres ».") } }
            is ApiResult.Err -> result.error.userMessage
        }
    }

    /** Renommer : le CALENDAR_DEF fait foi, le titre de l'agenda Google suit. Couleur : CALENDAR_DEF. */
    fun updateCalendar(calendar: AppCalendar, name: String, color: String) = mutate("Enregistrement…", reloadMembers = false) { config ->
        val updated = calendar.copy(name = name, color = color)
        configRepository.saveCalendarDef(config.configCalendarId, updated).errorOrNull()?.let { return@mutate it.userMessage }
        if (name != calendar.name) {
            calendars.renameCalendar(calendar.googleCalendarId, EventMapper.calendarTitle(config.meta.familyName, name))
        }
        if (color != calendar.color) calendars.subscribe(calendar.googleCalendarId, color, hidden = false)
        null
    }

    fun deleteCalendar(calendar: AppCalendar) = mutate("Suppression de ${calendar.name}…") { config ->
        admin.deleteCalendar(config, calendar.googleCalendarId).errorOrNull()?.userMessage
            .also { if (it == null) _state.update { s -> s.copy(missingCalendars = s.missingCalendars - calendar.googleCalendarId) } }
    }

    // ------------------------------------------------------------------ Congés collectifs

    fun loadHolidays(year: Int = _state.value.holidaysYear) = viewModelScope.launch {
        val config = config.value ?: return@launch
        _state.update { it.copy(holidaysYear = year, holidays = null) }
        val result = calendars.getHolidays(config.meta.holidaysCalId, config.meta.publicHolidaysCalId, LocalDate.of(year, 1, 1), LocalDate.of(year + 1, 1, 1))
        when (result) {
            is ApiResult.Ok -> _state.update { it.copy(holidays = result.value.sortedBy { h -> h.start }) }
            is ApiResult.Err -> _state.update { it.copy(holidays = emptyList(), error = result.error.userMessage) }
        }
    }

    fun saveHoliday(holiday: Holiday) = mutate("Enregistrement du congé…", reloadMembers = false) { config ->
        calendars.saveCollectiveHoliday(config.meta.holidaysCalId, holiday).errorOrNull()?.userMessage
            .also { loadHolidays() }
    }

    fun deleteHoliday(holiday: Holiday) = mutate("Suppression du congé…", reloadMembers = false) { config ->
        val id = holiday.googleEventId ?: return@mutate null
        calendars.deleteCollectiveHoliday(config.meta.holidaysCalId, id).errorOrNull()?.userMessage
            .also { loadHolidays() }
    }

    /** Zone de vacances scolaires : les vacances de la zone sont importées dans les congés collectifs. */
    fun setSchoolZone(zone: String?) = mutate(
        if (zone == null) "Retrait des vacances scolaires…" else "Import des vacances scolaires (zone $zone)…",
        reloadMembers = false
    ) { config ->
        when (val result = admin.applySchoolZone(config, zone)) {
            is ApiResult.Ok -> null.also {
                _state.update { s -> s.copy(info = if (zone == null) "Vacances scolaires retirées." else "${result.value} période(s) de vacances scolaires (zone $zone).") }
                loadHolidays()
            }
            is ApiResult.Err -> "Import impossible : ${result.error.userMessage}"
        }
    }

    fun setPublicHolidaysCalendar(calendarId: String?) = mutate("Enregistrement…", reloadMembers = false) { config ->
        configRepository.saveMeta(config.configCalendarId, config.meta.copy(publicHolidaysCalId = calendarId)).errorOrNull()?.userMessage
            .also { if (it == null) loadHolidays() }
    }

    companion object {
        /** Agendas publics Google proposés (§9.5) ; France par défaut. */
        val PUBLIC_HOLIDAY_CALENDARS = listOf(
            EventMapper.DEFAULT_PUBLIC_HOLIDAYS_CAL_ID to "France",
            "fr.be#holiday@group.v.calendar.google.com" to "Belgique",
            "fr.ch#holiday@group.v.calendar.google.com" to "Suisse",
            "fr.canadian#holiday@group.v.calendar.google.com" to "Canada",
            null to "Aucun"
        )
    }
}
