package com.familyplanner.ui.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.model.AppConfig
import com.familyplanner.data.model.Session
import com.familyplanner.data.model.BatchAction
import com.familyplanner.data.model.BatchProgress
import com.familyplanner.data.model.ConflictStrategy
import com.familyplanner.data.model.HolidaySource
import com.familyplanner.data.planning.MonthData
import com.familyplanner.data.planning.MultiDayPlanner
import com.familyplanner.data.planning.PlannedBatch
import com.familyplanner.data.repository.BatchOperationsRepository
import com.familyplanner.data.planning.MonthLoad
import com.familyplanner.data.planning.PlanningStore
import com.familyplanner.data.session.AuthState
import com.familyplanner.data.session.PreferencesStore
import com.familyplanner.data.session.SessionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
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
    // Calculés une fois par contexte : une nouvelle liste à chaque lecture forçait la grille à se
    // recomposer entièrement.
    val visibleCalendars: List<AppCalendar> = calendars.filter { it.googleCalendarId !in hiddenIds }
    val writableCalendars: List<AppCalendar> = calendars.filter { session.canWrite(it.googleCalendarId) }

    /** Couleur et code de chaque type, pour les bandes de la grille. */
    val bandStyles: Map<String, BandStyle> = bandStylesOf(config)
}

/** Multi-sélection (§9.3). */
data class SelectionState(
    val active: Boolean = false,
    val dates: Set<LocalDate> = emptySet(),
    /** Dernier jour touché : origine de la plage d'un appui long. */
    val anchor: LocalDate? = null
)

/** Réglages du bandeau d'actions, aperçu et exécution. */
data class BatchUiState(
    val calendarId: String? = null,
    val clear: Boolean = false,
    val typeId: String? = null,
    val skipWeekends: Boolean = true,
    val skipHolidays: Boolean = true,
    val strategy: ConflictStrategy = ConflictStrategy.REPLACE,
    val preparing: Boolean = false,
    val preview: PlannedBatch? = null,
    val progress: BatchProgress? = null,
    val cancelled: Boolean = false,
    val error: String? = null
) {
    val running: Boolean get() = progress is BatchProgress.Running
}

/** Config, droits, connexion et filtre, combinés pour les écrans de planning. */
fun planningContext(sessionManager: SessionManager, preferences: PreferencesStore): Flow<PlanningContext?> = combine(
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
    private val preferences: PreferencesStore,
    private val batchRepository: BatchOperationsRepository
) : ViewModel() {

    val context: StateFlow<PlanningContext?> =
        planningContext(sessionManager, preferences).stateIn(viewModelScope, SharingStarted.Eagerly, null)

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

    // ---------------------------------------------------------------------------------------
    // Multi-sélection (§9.3)
    // ---------------------------------------------------------------------------------------

    private val _selection = MutableStateFlow(SelectionState())
    val selection: StateFlow<SelectionState> = _selection.asStateFlow()

    private val _batch = MutableStateFlow(BatchUiState())
    val batch: StateFlow<BatchUiState> = _batch.asStateFlow()

    private var batchJob: Job? = null

    /** Bouton de la barre d'outils, ou appui long sur un jour (déjà sélectionné). */
    fun enterSelection(date: LocalDate? = null) {
        val ctx = context.value ?: return
        _selection.value = SelectionState(active = true, dates = setOfNotNull(date), anchor = date)
        _batch.update {
            val calendarId = it.calendarId?.takeIf { id -> ctx.session.canWrite(id) } ?: ctx.writableCalendars.firstOrNull()?.googleCalendarId
            BatchUiState(
                typeId = defaultType(ctx.config, calendarId, it.typeId),
                calendarId = calendarId,
                skipWeekends = it.skipWeekends,
                skipHolidays = it.skipHolidays,
                strategy = it.strategy,
                clear = it.clear
            )
        }
    }

    fun exitSelection() {
        if (_batch.value.running) return
        _selection.value = SelectionState()
        _batch.update { it.copy(preview = null, progress = null, error = null) }
    }

    fun toggle(date: LocalDate) = _selection.update {
        it.copy(dates = if (date in it.dates) it.dates - date else it.dates + date, anchor = date)
    }

    /** Appui long : toute la plage entre le dernier jour touché et ce jour (pas de glisser). */
    fun selectRangeTo(date: LocalDate) = _selection.update { sel ->
        val anchor = sel.anchor ?: return@update sel.copy(dates = sel.dates + date, anchor = date)
        val (start, end) = if (anchor.isBefore(date)) anchor to date else date to anchor
        val range = generateSequence(start) { it.plusDays(1) }.takeWhile { !it.isAfter(end) }.toSet()
        sel.copy(dates = sel.dates + range, anchor = date)
    }

    /** Changer de calendrier peut rendre le type choisi inapplicable (type propre à un autre). */
    fun setBatchCalendar(id: String) = _batch.update {
        it.copy(calendarId = id, typeId = context.value?.let { ctx -> defaultType(ctx.config, id, it.typeId) })
    }

    private fun defaultType(config: AppConfig, calendarId: String?, current: String?): String? {
        calendarId ?: return null
        val types = config.activeTypesFor(calendarId)
        return current?.takeIf { id -> types.any { t -> t.typeId == id } } ?: types.firstOrNull()?.typeId
    }
    fun setBatchClear(clear: Boolean) = _batch.update { it.copy(clear = clear) }
    fun setBatchType(typeId: String) = _batch.update { it.copy(typeId = typeId) }
    fun setSkipWeekends(value: Boolean) = _batch.update { it.copy(skipWeekends = value) }
    fun setSkipHolidays(value: Boolean) = _batch.update { it.copy(skipHolidays = value) }
    fun setStrategy(value: ConflictStrategy) = _batch.update { it.copy(strategy = value) }

    /** Aperçu obligatoire : les mois concernés sont chargés, puis le plan est calculé. */
    fun preparePreview() = viewModelScope.launch {
        val dates = _selection.value.dates
        if (dates.isEmpty()) return@launch
        _batch.update { it.copy(preparing = true, error = null) }
        val planned = plan(dates)
        _batch.update { it.copy(preparing = false, preview = planned) }
    }

    private suspend fun plan(dates: Set<LocalDate>, forceReload: Boolean = false): PlannedBatch? {
        val ctx = context.value ?: return null
        val b = _batch.value
        val calendarId = b.calendarId ?: return null
        val action = if (b.clear) BatchAction.Clear else BatchAction.ApplyType(b.typeId ?: return null, b.strategy)
        for (month in dates.map { YearMonth.from(it) }.toSet()) {
            val loaded = store.months.value[month]
            if (forceReload || loaded == null || loaded.fromCache || calendarId in loaded.failedCalendars) {
                val result = store.loadMonth(month, ctx.config, ctx.session, ctx.offline)
                if (result !is MonthLoad.Loaded || calendarId in result.data.failedCalendars) {
                    _batch.update { it.copy(error = "Le mois de ${formatMonthYear(month)} n'a pas pu être chargé. Réessayez.") }
                    return null
                }
            }
        }
        return MultiDayPlanner.plan(
            dates = dates,
            googleCalendarId = calendarId,
            action = action,
            skipWeekends = b.skipWeekends,
            skipHolidays = b.skipHolidays,
            // Les vacances scolaires ne sont pas des jours chômés : elles ne sont pas ignorées.
            isHoliday = { date -> store.get(date)?.holidaysOn(date)?.any { it.source != HolidaySource.SCHOOL } == true },
            existing = { date -> store.get(date)?.event(calendarId, date) }
        )
    }

    fun cancelPreview() = _batch.update { it.copy(preview = null) }

    fun confirmBatch() {
        val planned = _batch.value.preview ?: return
        _batch.update { it.copy(preview = null) }
        run(planned)
    }

    private fun run(planned: PlannedBatch) {
        val ctx = context.value ?: return
        val action = planned.plan.action
        val label = (action as? BatchAction.ApplyType)?.let { ctx.config.typeById(it.typeId)?.label }
        _batch.update { it.copy(progress = BatchProgress.Running(0, planned.plan.total), cancelled = false) }
        batchJob = viewModelScope.launch {
            batchRepository.execute(planned.plan, label, ctx.session.user.userId) { calendarId, date, event ->
                store.updateDay(calendarId, date, event)
            }.collect { progress -> _batch.update { it.copy(progress = progress) } }
        }
    }

    /** Annulation : ce qui a déjà été fait reste fait, et le rapport le précise. */
    fun cancelBatch() {
        val running = _batch.value.progress as? BatchProgress.Running ?: return
        batchJob?.cancel()
        _batch.update { it.copy(progress = BatchProgress.Done(running.processed, emptyList()), cancelled = true) }
    }

    /** « Réessayer les échecs » : nouveau plan sur les dates en échec, données relues. */
    fun retryFailures() = viewModelScope.launch {
        val done = _batch.value.progress as? BatchProgress.Done ?: return@launch
        val dates = done.failed.map { it.date }.toSet()
        _batch.update { it.copy(progress = null, preparing = true) }
        val planned = plan(dates, forceReload = true)
        _batch.update { it.copy(preparing = false) }
        if (planned != null) run(planned)
    }

    fun closeReport() {
        _batch.update { it.copy(progress = null, cancelled = false) }
        exitSelection()
        refresh()
    }

    private companion object {
        const val STALE_MS = 60_000L
    }
}
