package com.familyplanner.data.planning

import com.familyplanner.data.cache.MonthCache
import com.familyplanner.data.google.ApiResult
import com.familyplanner.data.google.ErrorKind
import com.familyplanner.data.google.EventMapper
import com.familyplanner.data.model.AppConfig
import com.familyplanner.data.model.AppEvent
import com.familyplanner.data.model.Holiday
import com.familyplanner.data.model.Session
import com.familyplanner.data.repository.GoogleCalendarRepository
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton

/** Saisies et jours fériés d'un mois. */
data class MonthData(
    val month: YearMonth,
    /** googleCalendarId → (date → saisie). */
    val events: Map<String, Map<LocalDate, AppEvent>>,
    val holidays: List<Holiday>,
    /** Calendriers en échec : ils sont signalés sans faire échouer le mois (B06). */
    val failedCalendars: Set<String>,
    val loadedAtEpochMs: Long,
    /** Données lues dans le cache local (hors ligne). */
    val fromCache: Boolean = false
) {
    fun event(googleCalendarId: String, date: LocalDate): AppEvent? = events[googleCalendarId]?.get(date)
    fun holidaysOn(date: LocalDate): List<Holiday> = holidaysByDate[date] ?: holidays.filter { it.covers(date) }

    /** Index par jour du mois, calculé une fois : la grille interroge chacune de ses 42 cases. */
    private val holidaysByDate: Map<LocalDate, List<Holiday>> by lazy {
        (1..month.lengthOfMonth()).associate { day ->
            val date = month.atDay(day)
            date to holidays.filter { it.covers(date) }
        }
    }
}

/** Résultat d'un chargement de mois. */
sealed class MonthLoad {
    data class Loaded(val data: MonthData) : MonthLoad()
    /** Hors ligne et jamais chargé : « Données indisponibles hors ligne ». */
    object UnavailableOffline : MonthLoad()
    data class Failed(val message: String, val kind: ErrorKind) : MonthLoad()
}

/**
 * Données par mois, partagées par la vue mensuelle, la feuille du jour et le récapitulatif
 * (§10). Une requête par calendrier accessible plus une pour les jours fériés, en parallèle
 * (l'exécuteur en limite le nombre).
 */
@Singleton
class PlanningStore @Inject constructor(
    private val calendars: GoogleCalendarRepository,
    private val cache: MonthCache
) {
    private val _months = MutableStateFlow<Map<YearMonth, MonthData>>(emptyMap())
    val months: StateFlow<Map<YearMonth, MonthData>> = _months.asStateFlow()

    fun get(date: LocalDate): MonthData? = _months.value[YearMonth.from(date)]

    suspend fun loadMonth(month: YearMonth, config: AppConfig, session: Session, offline: Boolean): MonthLoad {
        if (offline) return loadFromCache(month)

        val from = month.atDay(1)
        val to = month.plusMonths(1).atDay(1)
        val calendarIds = config.calendars.map { it.googleCalendarId }.filter { it in session.access }

        val (results, holidays) = coroutineScope {
            val perCalendar = calendarIds.map { id -> async { id to calendars.getEvents(id, from, to) } }
            val holidays = async { calendars.getHolidays(config.meta.holidaysCalId, config.meta.publicHolidaysCalId, from, to) }
            perCalendar.awaitAll() to holidays.await()
        }

        val errors = results.mapNotNull { (_, r) -> r.errorOrNull() } + listOfNotNull(holidays.errorOrNull())
        // Tout est en échec faute de réseau : bascule sur le cache.
        if (errors.isNotEmpty() && errors.size == results.size + 1 && errors.all { it.kind == ErrorKind.NETWORK }) {
            return loadFromCache(month)
        }
        // Session expirée : ce n'est pas un mois vide (B11).
        errors.firstOrNull { it.kind == ErrorKind.AUTH }?.let { return MonthLoad.Failed(it.userMessage, it.kind) }

        val events = results.mapNotNull { (id, r) -> r.getOrNull()?.let { id to EventMapper.dedupeByDate(it) } }.toMap()
        val data = MonthData(
            month = month,
            events = events,
            holidays = holidays.getOrNull() ?: _months.value[month]?.holidays.orEmpty(),
            failedCalendars = results.filter { it.second !is ApiResult.Ok }.map { it.first }.toSet(),
            loadedAtEpochMs = System.currentTimeMillis()
        )
        _months.update { it + (month to data) }
        if (data.failedCalendars.isEmpty()) {
            cache.saveMonth(month, events.mapValues { it.value.values.toList() }, data.holidays)
        }
        return MonthLoad.Loaded(data)
    }

    private suspend fun loadFromCache(month: YearMonth): MonthLoad {
        val cached = cache.loadMonth(month) ?: return MonthLoad.UnavailableOffline
        val data = MonthData(
            month = month,
            events = cached.events.mapValues { (_, list) -> list.associateBy { it.date } },
            holidays = cached.holidays,
            failedCalendars = emptySet(),
            loadedAtEpochMs = cached.loadedAtEpochMs,
            fromCache = true
        )
        _months.update { it + (month to data) }
        return MonthLoad.Loaded(data)
    }

    /** Mise à jour après une écriture confirmée par Google (§12.4). */
    fun updateDay(googleCalendarId: String, date: LocalDate, event: AppEvent?) {
        val month = YearMonth.from(date)
        _months.update { all ->
            val data = all[month] ?: return@update all
            val calendarEvents = data.events[googleCalendarId].orEmpty().toMutableMap()
            if (event == null) calendarEvents.remove(date) else calendarEvents[date] = event
            all + (month to data.copy(events = data.events + (googleCalendarId to calendarEvents)))
        }
    }

    /** Relecture d'un jour (après un conflit ou un refus). */
    suspend fun reloadDay(googleCalendarId: String, date: LocalDate): ApiResult<AppEvent?> {
        val result = calendars.getDay(googleCalendarId, date)
        result.getOrNull().let { if (result.isOk) updateDay(googleCalendarId, date, it) }
        return result
    }

    fun clear() {
        _months.value = emptyMap()
    }
}
