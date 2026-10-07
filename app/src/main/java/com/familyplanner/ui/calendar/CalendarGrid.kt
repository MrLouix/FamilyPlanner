package com.familyplanner.ui.calendar

import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/** Case de la grille mensuelle. */
data class CalendarDay(
    val date: LocalDate,
    val dayOfMonth: Int,
    val isCurrentMonth: Boolean
)

/**
 * Grille de 6 semaines (42 cases) commençant le lundi, complétée par les jours des mois
 * précédent et suivant.
 */
fun buildCalendarDays(yearMonth: YearMonth): List<CalendarDay> {
    val firstDay = yearMonth.atDay(1)
    val gridStart = firstDay.minusDays((firstDay.dayOfWeek.value - 1).toLong())
    return (0 until 42).map { offset ->
        val date = gridStart.plusDays(offset.toLong())
        CalendarDay(date, date.dayOfMonth, YearMonth.from(date) == yearMonth)
    }
}

/** « Octobre 2026 ». */
fun formatMonthYear(yearMonth: YearMonth): String =
    yearMonth.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.FRENCH)
        .replaceFirstChar { it.titlecase(Locale.FRENCH) } + " ${yearMonth.year}"
