package com.familyplanner.ui.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.model.AppConfig
import com.familyplanner.data.model.Session
import com.familyplanner.data.planning.MonthData
import com.familyplanner.data.planning.MonthLoad
import com.familyplanner.data.planning.PlanningStore
import com.familyplanner.data.session.AuthState
import com.familyplanner.data.session.PreferencesStore
import com.familyplanner.data.session.SessionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.YearMonth
import javax.inject.Inject

/** Contexte commun aux écrans de planning : config, session, calendriers affichés. */
data class PlanningContext(
    val config: AppConfig,
    val session: Session,
    val offline: Boolean,
    /** Calendriers accessibles, dans l'ordre d'affichage (§9.1). */
    val calendars: List<AppCalendar>,
    val hiddenIds: Set<String>
) {
    val visibleCalendars: List<AppCalendar> get() = calendars.filter { it.googleCalendarId !in hiddenIds }
    val writableCalendars: List<AppCalendar> get() = calendars.filter { session.canWrite(it.googleCalendarId) }
}

data class MonthStatus(
    val month: YearMonth = YearMonth.now(),
    val loading: Boolean = false,
    val error: String? = null,
    val unavailableOffline: Boolean = false
)

@HiltViewModel
class MonthlyCalendarViewModel @Inject constructor(
    private val sessionManager: SessionManager,
    private val store: PlanningStore,
    private val preferences: PreferencesStore
) : ViewModel() {

    val context: StateFlow<PlanningContext?> = combine(
        sessionManager.state, sessionManager.config, preferences.hiddenCalendars
    ) { state, config, hidden ->
        val ready = state as? AuthState.Ready ?: return@combine null
        config ?: return@combine null
        PlanningContext(
            config = config,
            session = ready.session,
            offline = ready.offline,
            calendars = config.sortedCalendars.filter { it.googleCalendarId in ready.session.access },
            hiddenIds = hidden
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _status = MutableStateFlow(MonthStatus())
    val status: StateFlow<MonthStatus> = _status

    val months: StateFlow<Map<YearMonth, MonthData>> = store.months

    private var loadJob: Job? = null

    init {
        // Recharge quand la config, les droits ou la connexion changent.
        viewModelScope.launch {
            context.map { it?.let { c -> Triple(c.config, c.session, c.offline) } }
                .distinctUntilChanged()
                .collect { if (it != null) showMonth(_status.value.month, force = true) }
        }
    }

    /**
     * Affiche un mois. Le chargement précédent est annulé : la grille suit toujours le dernier
     * mois demandé (B16). Les mois voisins sont préchargés.
     */
    fun showMonth(month: YearMonth, force: Boolean = false) {
        _status.update { it.copy(month = month, error = null, unavailableOffline = false) }
        val ctx = context.value ?: return
        val cached = store.months.value[month]
        val fresh = cached != null && !cached.fromCache && System.currentTimeMillis() - cached.loadedAtEpochMs < STALE_MS
        if (fresh && !force) return
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _status.update { it.copy(loading = true) }
            val result = store.loadMonth(month, ctx.config, ctx.session, ctx.offline)
            _status.update {
                when (result) {
                    is MonthLoad.Loaded -> it.copy(loading = false)
                    MonthLoad.UnavailableOffline -> it.copy(loading = false, unavailableOffline = true)
                    is MonthLoad.Failed -> it.copy(loading = false, error = result.message)
                }
            }
            if (result is MonthLoad.Loaded && !ctx.offline) {
                for (neighbour in listOf(month.plusMonths(1), month.minusMonths(1))) {
                    if (store.months.value[neighbour] == null) store.loadMonth(neighbour, ctx.config, ctx.session, offline = false)
                }
            }
        }
    }

    fun refresh() = showMonth(_status.value.month, force = true)

    /** Retour au premier plan : rechargement si le dernier chargement date de plus d'une minute (§10). */
    fun onResume() = showMonth(_status.value.month)

    fun setHidden(ids: Set<String>) = viewModelScope.launch { preferences.setHiddenCalendars(ids) }

    private companion object {
        const val STALE_MS = 60_000L
    }
}
