package com.familyplanner.data.planning

import com.familyplanner.data.cache.CachedMonth
import com.familyplanner.data.cache.MonthCache
import com.familyplanner.data.google.ErrorKind
import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.model.AppConfig
import com.familyplanner.data.model.AppEvent
import com.familyplanner.data.model.AppUser
import com.familyplanner.data.model.CalendarRole
import com.familyplanner.data.model.ConfigMeta
import com.familyplanner.data.model.Holiday
import com.familyplanner.data.model.Session
import com.familyplanner.testing.FakeCalendarRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

class PlanningStoreTest {

    private val user = AppUser("u1", "Papa", "papa@gmail.com")
    private val config = AppConfig(
        "config", ConfigMeta("Famille", "holidays", null, true), listOf(user),
        listOf(AppCalendar("a", "A", "#4285F4"), AppCalendar("b", "B", "#34A853"), AppCalendar("c", "C", "#EA4335")),
        emptyList()
    )
    // Pas d'accès à C : il n'est pas chargé.
    private val session = Session(user, false, mapOf("a" to CalendarRole.WRITER, "b" to CalendarRole.READER))
    private val october = YearMonth.of(2026, 10)

    private class MemoryCache : MonthCache {
        val months = mutableMapOf<YearMonth, CachedMonth>()
        override suspend fun saveMonth(month: YearMonth, events: Map<String, List<AppEvent>>, holidays: List<Holiday>) {
            months[month] = CachedMonth(month.toString(), 1L, events, holidays)
        }
        override suspend fun loadMonth(month: YearMonth) = months[month]
    }

    private fun event(cal: String, date: LocalDate) =
        AppEvent("fp$date", cal, date, "t", "", "u1", Instant.EPOCH, "e")

    @Test
    fun `un calendrier en échec n'empêche pas l'affichage des autres`() = runTest {
        val repo = FakeCalendarRepository().apply {
            put(event("a", LocalDate.of(2026, 10, 1)))
            failingCalendars["b"] = ErrorKind.NOT_FOUND
        }
        val load = PlanningStore(repo, MemoryCache()).loadMonth(october, config, session, offline = false)

        val data = (load as MonthLoad.Loaded).data
        assertEquals(setOf("b"), data.failedCalendars)
        assertTrue(data.event("a", LocalDate.of(2026, 10, 1)) != null)
    }

    @Test
    fun `une session expirée est une erreur, pas un mois vide`() = runTest {
        val repo = FakeCalendarRepository().apply { failingCalendars["a"] = ErrorKind.AUTH }
        val load = PlanningStore(repo, MemoryCache()).loadMonth(october, config, session, offline = false)
        assertEquals(ErrorKind.AUTH, (load as MonthLoad.Failed).kind)
    }

    @Test
    fun `hors ligne, le mois est lu dans le cache, sinon indisponible`() = runTest {
        val repo = FakeCalendarRepository().apply { put(event("a", LocalDate.of(2026, 10, 12))) }
        val cache = MemoryCache()
        val store = PlanningStore(repo, cache)
        store.loadMonth(october, config, session, offline = false)

        val offline = PlanningStore(repo, cache).loadMonth(october, config, session, offline = true) as MonthLoad.Loaded
        assertTrue(offline.data.fromCache)
        assertTrue(offline.data.event("a", LocalDate.of(2026, 10, 12)) != null)
        assertEquals(MonthLoad.UnavailableOffline, store.loadMonth(october.plusMonths(3), config, session, offline = true))
    }

    @Test
    fun `une coupure partielle signale les calendriers sans basculer sur le cache`() = runTest {
        val repo = FakeCalendarRepository()
        val cache = MemoryCache().apply { months[october] = CachedMonth("2026-10", 1L, emptyMap(), emptyList()) }
        repo.failingCalendars["a"] = ErrorKind.NETWORK
        repo.failingCalendars["b"] = ErrorKind.NETWORK
        // Les jours fériés réussissent : ce n'est pas une coupure complète, pas de cache.
        val partial = PlanningStore(repo, cache).loadMonth(october, config, session, offline = false) as MonthLoad.Loaded
        assertEquals(setOf("a", "b"), partial.data.failedCalendars)
    }
}
