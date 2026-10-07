package com.familyplanner.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

/**
 * Tests de [buildCalendarDays] : la grille mensuelle (6 semaines de lundi à dimanche).
 */
class BuildCalendarDaysTest {

    @Test
    fun `les jours du mois précédent sont dans l'ordre chronologique`() {
        // Octobre 2026 commence un jeudi : la grille s'ouvre sur les 28, 29 et 30 septembre (B29).
        val days = buildCalendarDays(YearMonth.of(2026, 10), emptyMap())

        assertEquals(
            listOf(LocalDate.of(2026, 9, 28), LocalDate.of(2026, 9, 29), LocalDate.of(2026, 9, 30)),
            days.take(3).map { it.date }
        )
        assertEquals(LocalDate.of(2026, 10, 1), days[3].date)
    }

    @Test
    fun `un mois qui commence un lundi n'a aucun jour du mois précédent`() {
        // Juin 2026 commence un lundi.
        val days = buildCalendarDays(YearMonth.of(2026, 6), emptyMap())

        assertEquals(LocalDate.of(2026, 6, 1), days.first().date)
    }

    @Test
    fun `chaque mois donne 42 jours consécutifs à partir d'un lundi`() {
        // 4 ans : tous les jours de début de mois, et un février bissextile (2024).
        var month = YearMonth.of(2024, 1)
        repeat(48) {
            val days = buildCalendarDays(month, emptyMap())

            assertEquals("$month : nombre de cases", 42, days.size)
            assertEquals("$month : premier jour", DayOfWeek.MONDAY, days.first().date!!.dayOfWeek)
            days.zipWithNext().forEach { (day, next) ->
                assertEquals("$month : jours consécutifs", day.date!!.plusDays(1), next.date)
            }
            days.forEach { day ->
                assertEquals("$month : ${day.date}", YearMonth.from(day.date) == month, day.isCurrentMonth)
                assertEquals("$month : ${day.date}", day.date!!.dayOfMonth, day.dayOfMonth)
            }
            month = month.plusMonths(1)
        }
    }
}
