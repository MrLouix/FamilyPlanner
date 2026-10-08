package com.familyplanner.data.holidays

import com.familyplanner.data.google.EventMapper
import com.familyplanner.data.model.HolidaySource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SchoolHolidaysSourceTest {

    /** Extrait réel de l'API (zone A), une ligne par académie. */
    private val body = """
        {"total_count": 6, "results": [
          {"description": "Vacances de la Toussaint", "population": "-", "start_date": "2025-10-17T22:00:00+00:00", "end_date": "2025-11-02T23:00:00+00:00", "location": "Besançon", "zones": "Zone A", "annee_scolaire": "2025-2026"},
          {"description": "Vacances de la Toussaint", "population": "-", "start_date": "2025-10-17T22:00:00+00:00", "end_date": "2025-11-02T23:00:00+00:00", "location": "Lyon", "zones": "Zone A", "annee_scolaire": "2025-2026"},
          {"description": "Vacances d'Été", "population": "Élèves", "start_date": "2026-07-03T22:00:00+00:00", "end_date": "2026-08-31T22:00:00+00:00", "location": "Bordeaux", "zones": "Zone A", "annee_scolaire": "2025-2026"},
          {"description": "Vacances d'Été", "population": "Enseignants", "start_date": "2026-07-03T22:00:00+00:00", "end_date": "2026-08-30T22:00:00+00:00", "location": "Bordeaux", "zones": "Zone A", "annee_scolaire": "2025-2026"},
          {"description": "Pont de l'Ascension", "population": "-", "start_date": "2027-05-06T22:00:00+00:00", "end_date": "2027-05-06T22:00:00+00:00", "location": "Grenoble", "zones": "Zone A", "annee_scolaire": "2026-2027"},
          {"description": "Vacances de Noël", "population": "-", "start_date": "2025-12-19T23:00:00+00:00", "end_date": "2026-01-04T23:00:00+00:00", "location": "Lyon", "zones": "Zone A", "annee_scolaire": "2025-2026"}
        ]}
    """.trimIndent()

    @Test
    fun `périodes dédoublonnées, élèves seulement, dates de Paris et jour de reprise exclu`() {
        val holidays = SchoolHolidaysSource.parse(body, "A")
        assertEquals(4, holidays.size)
        val toussaint = holidays.first()
        // Du samedi 18 octobre au dimanche 2 novembre ; reprise le lundi 3
        assertEquals(LocalDate.of(2025, 10, 18), toussaint.start)
        assertEquals(LocalDate.of(2025, 11, 2), toussaint.endInclusive)
        assertEquals(HolidaySource.SCHOOL, toussaint.source)
        assertEquals("A", toussaint.zone)
        // Noël : minuit de Paris en heure d'hiver (23:00 UTC)
        val noel = holidays.single { it.label == "Vacances de Noël" }
        assertEquals(LocalDate.of(2025, 12, 20), noel.start)
        assertEquals(LocalDate.of(2026, 1, 4), noel.endInclusive)
        // Été : la ligne « Élèves » est retenue
        assertEquals(LocalDate.of(2026, 8, 31), holidays.single { it.label == "Vacances d'Été" }.endInclusive)
        // Début = fin : un seul jour
        val pont = holidays.single { it.label == "Pont de l'Ascension" }
        assertEquals(pont.start, pont.endInclusive)
    }

    @Test
    fun `l'ID d'une période est stable et dépend de la zone`() {
        val a = SchoolHolidaysSource.parse(body, "A").first()
        val again = SchoolHolidaysSource.parse(body, "A").first()
        assertEquals(EventMapper.schoolHolidayEventId(a), EventMapper.schoolHolidayEventId(again))
        assertNotEquals(EventMapper.schoolHolidayEventId(a), EventMapper.schoolHolidayEventId(a.copy(zone = "B")))
        assertTrue(Regex("^[a-v0-9]{5,1024}$").matches(EventMapper.schoolHolidayEventId(a)))
    }

    @Test
    fun `réponse vide ou inattendue`() {
        assertEquals(0, SchoolHolidaysSource.parse("{}", "A").size)
    }
}
