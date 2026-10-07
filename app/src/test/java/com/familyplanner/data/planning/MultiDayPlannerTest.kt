package com.familyplanner.data.planning

import com.familyplanner.data.model.AppEvent
import com.familyplanner.data.model.BatchAction
import com.familyplanner.data.model.ConflictStrategy
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class MultiDayPlannerTest {

    // Du lundi 5 au dimanche 18 octobre 2026 : 14 jours dont 4 de week-end.
    private val dates = (5..18).map { LocalDate.of(2026, 10, it) }
    private val holiday = LocalDate.of(2026, 10, 7)

    private fun event(day: Int, typeId: String) =
        AppEvent("fp$day", "cal", LocalDate.of(2026, 10, day), typeId, "note $day", null, Instant.EPOCH, "e")

    private val existing = mapOf(
        LocalDate.of(2026, 10, 6) to event(6, "conge"),
        LocalDate.of(2026, 10, 8) to event(8, "travail")
    )

    private fun plan(action: BatchAction, skipWeekends: Boolean = true, skipHolidays: Boolean = true) =
        MultiDayPlanner.plan(dates, "cal", action, skipWeekends, skipHolidays, { it == holiday }, { existing[it] })

    @Test
    fun `appliquer un type en remplaçant`() {
        val planned = plan(BatchAction.ApplyType("travail", ConflictStrategy.REPLACE))
        // 14 jours - 4 week-ends - 1 férié - le 8 déjà « travail » = 8 jours écrits, dont le 6 remplacé
        assertEquals(listOf(event(6, "conge")), planned.plan.toReplace)
        assertEquals(7, planned.plan.toCreate.size)
        assertEquals(5 + 1, planned.plan.skipped.size)
        assertEquals(SkipReason.HOLIDAY, planned.skipReasons[holiday])
        assertEquals(SkipReason.UNCHANGED, planned.skipReasons[LocalDate.of(2026, 10, 8)])
        assertEquals(
            "14 jour(s) sélectionné(s) : 7 créé(s), 1 remplacé(s), 6 ignoré(s) (4 week-ends, 1 fériés et congés, 1 déjà de ce type)",
            planned.summary()
        )
    }

    @Test
    fun `appliquer un type en conservant l'existant`() {
        val planned = plan(BatchAction.ApplyType("teletravail", ConflictStrategy.SKIP), skipWeekends = false, skipHolidays = false)
        assertEquals(12, planned.plan.toCreate.size)
        assertEquals(emptyList<AppEvent>(), planned.plan.toReplace)
        assertEquals(SkipReason.KEPT, planned.skipReasons[LocalDate.of(2026, 10, 6)])
    }

    @Test
    fun `effacer ne touche que les jours saisis`() {
        val planned = plan(BatchAction.Clear, skipWeekends = false, skipHolidays = false)
        assertEquals(existing.values.sortedBy { it.date }, planned.plan.toDelete)
        assertEquals(12, planned.plan.skipped.size)
        assertEquals(emptyList<LocalDate>(), planned.plan.toCreate)
    }

    @Test
    fun `les dates sont triées et dédoublonnées`() {
        val planned = MultiDayPlanner.plan(
            listOf(LocalDate.of(2026, 10, 9), LocalDate.of(2026, 10, 5), LocalDate.of(2026, 10, 9)), "cal",
            BatchAction.ApplyType("t", ConflictStrategy.REPLACE), false, false, { false }, { null }
        )
        assertEquals(listOf(LocalDate.of(2026, 10, 5), LocalDate.of(2026, 10, 9)), planned.plan.toCreate)
    }
}
