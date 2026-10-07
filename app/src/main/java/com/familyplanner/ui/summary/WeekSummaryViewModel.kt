package com.familyplanner.ui.summary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.familyplanner.data.planning.MonthData
import com.familyplanner.data.planning.MonthLoad
import com.familyplanner.data.planning.PlanningStore
import com.familyplanner.data.session.PreferencesStore
import com.familyplanner.data.session.SessionManager
import com.familyplanner.ui.calendar.PlanningContext
import com.familyplanner.ui.calendar.planningContext
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

data class WeekStatus(val loading: Boolean = false, val error: String? = null)

/** Récapitulatif d'aujourd'hui à J+6 (§9.4). */
@HiltViewModel
class WeekSummaryViewModel @Inject constructor(
    sessionManager: SessionManager,
    preferences: PreferencesStore,
    private val store: PlanningStore
) : ViewModel() {

    val context: StateFlow<PlanningContext?> =
        planningContext(sessionManager, preferences).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val months: StateFlow<Map<YearMonth, MonthData>> = store.months

    private val _status = MutableStateFlow(WeekStatus())
    val status: StateFlow<WeekStatus> = _status.asStateFlow()

    val days: List<LocalDate> get() = LocalDate.now().let { today -> (0L..6L).map { today.plusDays(it) } }

    /** Charge les mois couverts par la semaine (un ou deux). */
    fun load(force: Boolean = false) = viewModelScope.launch {
        val ctx = context.value ?: return@launch
        _status.value = WeekStatus(loading = true)
        var error: String? = null
        for (month in days.map { YearMonth.from(it) }.toSet()) {
            val cached = store.months.value[month]
            if (!force && cached != null && System.currentTimeMillis() - cached.loadedAtEpochMs < 60_000) continue
            when (val result = store.loadMonth(month, ctx.config, ctx.session, ctx.offline)) {
                is MonthLoad.Failed -> error = result.message
                MonthLoad.UnavailableOffline -> error = "Données indisponibles hors ligne"
                is MonthLoad.Loaded -> Unit
            }
        }
        _status.value = WeekStatus(loading = false, error = error)
    }
}
