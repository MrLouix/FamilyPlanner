package com.familyplanner.data.repository

import com.familyplanner.data.google.ErrorKind
import com.familyplanner.data.model.AppEvent
import com.familyplanner.data.model.BatchAction
import com.familyplanner.data.model.BatchProgress
import com.familyplanner.data.model.ConflictStrategy
import com.familyplanner.data.planning.MultiDayPlanner
import com.familyplanner.testing.FakeCalendarRepository
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class BatchOperationsRepositoryTest {

    private val dates = (1..30).map { LocalDate.of(2026, 11, it) }
    private val apply = BatchAction.ApplyType("travail", ConflictStrategy.REPLACE)

    private fun plan(repo: FakeCalendarRepository, dates: List<LocalDate>, action: BatchAction = apply) =
        MultiDayPlanner.plan(dates, "cal", action, false, false, { false }) { repo.day("cal", it).firstOrNull() }.plan

    @Test
    fun `coupure réseau au milieu d'un lot puis réessai sans doublon`() = runTest {
        // Scénario 2 du §14.2
        val repo = FakeCalendarRepository()
        val failing = setOf(LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 20))
        failing.forEach { repo.failingDates[it] = ErrorKind.NETWORK }
        val batch = BatchOperationsRepository(repo)

        val first = batch.execute(plan(repo, dates), "Travail", "u1").last() as BatchProgress.Done
        assertEquals(28, first.succeeded)
        assertEquals(failing, first.failed.map { it.date }.toSet())

        // Le réseau revient : on rejoue tout le lot, comme « Réessayer les échecs » sur un plan recalculé.
        repo.failingDates.clear()
        val retry = batch.execute(plan(repo, first.failed.map { it.date }), "Travail", "u1").last() as BatchProgress.Done
        assertEquals(2, retry.succeeded)
        assertTrue(retry.failed.isEmpty())
        dates.forEach { assertEquals("$it", 1, repo.day("cal", it).size) }
    }

    @Test
    fun `un conflit pendant le lot applique la stratégie Remplacer`() = runTest {
        val repo = FakeCalendarRepository()
        val date = LocalDate.of(2026, 11, 3)
        val p = plan(repo, listOf(date))
        // Un autre membre saisit le jour entre l'aperçu et l'exécution.
        repo.put(AppEvent("fp20261103", "cal", date, "conge", "note", "u2", Instant.EPOCH, "autre"))

        val done = BatchOperationsRepository(repo).execute(p, "Travail", "u1").last() as BatchProgress.Done
        assertEquals(1, done.succeeded)
        val saved = repo.day("cal", date).single()
        assertEquals("travail", saved.typeId)
        assertEquals("note", saved.note) // note existante conservée
    }

    @Test
    fun `un conflit pendant le lot respecte Conserver`() = runTest {
        val repo = FakeCalendarRepository()
        val date = LocalDate.of(2026, 11, 3)
        val p = plan(repo, listOf(date), BatchAction.ApplyType("travail", ConflictStrategy.SKIP))
        repo.put(AppEvent("fp20261103", "cal", date, "conge", "", "u2", Instant.EPOCH, "autre"))

        BatchOperationsRepository(repo).execute(p, "Travail", "u1").last()
        assertEquals("conge", repo.day("cal", date).single().typeId)
    }

    @Test
    fun `effacer un lot et suivre la progression`() = runTest {
        val repo = FakeCalendarRepository()
        val batch = BatchOperationsRepository(repo)
        batch.execute(plan(repo, dates.take(5)), "Travail", "u1").last()

        val updates = mutableListOf<LocalDate>()
        val progress = batch.execute(plan(repo, dates.take(5), BatchAction.Clear), null, "u1") { _, date, event ->
            if (event == null) updates += date
        }.toList()
        assertEquals(BatchProgress.Running(0, 5), progress.first())
        assertEquals(BatchProgress.Done(5, emptyList()), progress.last())
        assertEquals(dates.take(5).toSet(), updates.toSet())
        dates.take(5).forEach { assertTrue(repo.day("cal", it).isEmpty()) }
    }
}
