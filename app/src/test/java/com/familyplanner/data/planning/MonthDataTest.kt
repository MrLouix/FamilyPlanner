package com.familyplanner.data.planning

import com.familyplanner.data.model.Holiday
import com.familyplanner.data.model.HolidaySource
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class MonthDataTest {

    private val toussaint = Holiday("Vacances de la Toussaint", LocalDate.of(2026, 10, 17), LocalDate.of(2026, 11, 2), HolidaySource.SCHOOL)
    private val armistice = Holiday("Armistice", LocalDate.of(2026, 11, 11), LocalDate.of(2026, 11, 11), HolidaySource.PUBLIC)
    private val data = MonthData(YearMonth.of(2026, 11), emptyMap(), listOf(toussaint, armistice), emptySet(), 0L)

    @Test
    fun `jours du mois lus dans l'index`() {
        assertEquals(listOf(toussaint), data.holidaysOn(LocalDate.of(2026, 11, 2)))
        assertEquals(listOf(armistice), data.holidaysOn(LocalDate.of(2026, 11, 11)))
        assertEquals(emptyList<Holiday>(), data.holidaysOn(LocalDate.of(2026, 11, 3)))
    }

    @Test
    fun `jour hors du mois toujours calculé`() {
        assertEquals(listOf(toussaint), data.holidaysOn(LocalDate.of(2026, 10, 31)))
    }
}
