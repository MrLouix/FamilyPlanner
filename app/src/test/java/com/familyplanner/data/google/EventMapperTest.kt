package com.familyplanner.data.google

import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.model.AppUser
import com.familyplanner.data.model.ConfigMeta
import com.familyplanner.data.model.EventType
import com.familyplanner.data.model.Holiday
import com.familyplanner.data.model.HolidaySource
import com.google.api.client.util.DateTime
import com.google.api.services.calendar.model.Event
import com.google.api.services.calendar.model.EventDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class EventMapperTest {

    private val idChars = Regex("^[a-v0-9]{5,1024}$")

    @Test
    fun `les ID déterministes respectent le format Google`() {
        assertEquals("fp20260310", EventMapper.dayEventId(LocalDate.of(2026, 3, 10)))
        val uuid = "3f2b8c1e-9a4d-4e6f-8b7a-1c2d3e4f5a6b"
        listOf(
            EventMapper.dayEventId(LocalDate.of(2026, 3, 10)),
            EventMapper.userEventId(uuid),
            EventMapper.typeEventId(uuid),
            EventMapper.calendarDefEventId("abc@group.calendar.google.com"),
            EventMapper.META_EVENT_ID
        ).forEach { assertTrue(it, idChars.matches(it)) }
        assertEquals(35, EventMapper.calendarDefEventId("x@group.calendar.google.com").length)
        assertEquals(
            EventMapper.calendarDefEventId("x@group.calendar.google.com"),
            EventMapper.calendarDefEventId("x@group.calendar.google.com")
        )
    }

    @Test
    fun `allDayRange donne le jour et le lendemain, sans heure`() {
        val (start, end) = EventMapper.allDayRange(LocalDate.of(2026, 10, 31))
        assertEquals("2026-10-31", start.date.toStringRfc3339())
        assertEquals("2026-11-01", end.date.toStringRfc3339())
        assertNull(start.dateTime)
        val (s2, e2) = EventMapper.allDayRange(LocalDate.of(2026, 8, 3), LocalDate.of(2026, 8, 21))
        assertEquals("2026-08-03", s2.date.toStringRfc3339())
        assertEquals("2026-08-22", e2.date.toStringRfc3339())
    }

    @Test
    fun `une saisie écrite puis relue garde sa date, son type et sa note`() {
        val date = LocalDate.of(2026, 10, 1)
        val event = EventMapper.dayEvent(date, "type-1", "Télétravail", "note", "user-1")
            .setId("fp20261001").setEtag("\"e1\"").setUpdated(DateTime(1_000L))
        val read = EventMapper.toAppEvent("cal", event)!!
        assertEquals(date, read.date)
        assertEquals("type-1", read.typeId)
        assertEquals("note", read.note)
        assertEquals("user-1", read.updatedBy)
        assertEquals("\"e1\"", read.etag)
        assertEquals("transparent", event.transparency)
        assertFalse(event.reminders.useDefault)
    }

    @Test
    fun `la note est tronquée à 500 caractères`() {
        val event = EventMapper.dayEvent(LocalDate.of(2026, 1, 1), "t", "L", "x".repeat(800), "u")
        assertEquals(500, event.description.length)
    }

    @Test
    fun `les événements étrangers ou annulés sont ignorés`() {
        val foreign = Event().setId("abc").setStart(EventDateTime().setDate(DateTime("2026-10-01")))
        assertNull(EventMapper.toAppEvent("cal", foreign))
        val cancelled = EventMapper.dayEvent(LocalDate.of(2026, 10, 1), "t", "L", "", "u")
            .setId("fp20261001").setStatus("cancelled")
        assertNull(EventMapper.toAppEvent("cal", cancelled))
    }

    @Test
    fun `une saisie transformée en événement horaire prend sa date locale`() {
        // 23:30 le 9 mars à UTC-10 = 09:30 UTC le 10 mars : la date affichée reste le 9.
        val dateTime = DateTime(Instant.parse("2026-03-10T09:30:00Z").toEpochMilli(), -600)
        assertEquals(LocalDate.of(2026, 3, 9), EventMapper.readDate(EventDateTime().setDateTime(dateTime)))
        // Même instant à UTC+12 : 21:30 le 10 mars.
        val east = DateTime(Instant.parse("2026-03-10T09:30:00Z").toEpochMilli(), 720)
        assertEquals(LocalDate.of(2026, 3, 10), EventMapper.readDate(EventDateTime().setDateTime(east)))
    }

    @Test
    fun `une date all-day ne dépend pas du fuseau de l'appareil`() {
        val saved = java.util.TimeZone.getDefault()
        try {
            for (zone in listOf("Pacific/Honolulu", "Pacific/Auckland", "Europe/Paris")) {
                java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(zone))
                val event = EventMapper.dayEvent(LocalDate.of(2026, 10, 1), "t", "L", "", "u").setId("fp20261001")
                assertEquals(zone, LocalDate.of(2026, 10, 1), EventMapper.toAppEvent("cal", event)!!.date)
            }
        } finally {
            java.util.TimeZone.setDefault(saved)
        }
    }

    @Test
    fun `les doublons gardent la saisie la plus récente`() {
        fun saisie(id: String, updated: Long) = EventMapper.toAppEvent(
            "cal",
            EventMapper.dayEvent(LocalDate.of(2026, 10, 5), "t-$id", "L", "", "u")
                .setId(id).setUpdated(DateTime(updated))
        )!!
        val byDate = EventMapper.dedupeByDate(listOf(saisie("a", 1), saisie("b", 3), saisie("c", 2)))
        val kept = byDate.getValue(LocalDate.of(2026, 10, 5))
        assertEquals("b", kept.googleEventId)
        assertTrue(kept.hasDuplicates)
        assertEquals(setOf("a", "c"), kept.duplicateIds.toSet())
    }

    @Test
    fun `la configuration écrite puis relue est identique`() {
        val meta = ConfigMeta("Famille Martin", "hol@group", EventMapper.DEFAULT_PUBLIC_HOLIDAYS_CAL_ID, true)
        val user = AppUser("u-1", "Papa", "papa@gmail.com")
        val calendar = AppCalendar("c@group", "Papa", "#4285F4")
        val type = EventType("t-1", "Télétravail", "#34A853", active = false)
        val parsed = EventMapper.parseConfig(
            listOf(
                EventMapper.metaEvent(meta), EventMapper.userEvent(user),
                EventMapper.calendarDefEvent(calendar), EventMapper.eventTypeEvent(type)
            )
        )
        assertEquals(meta, parsed.meta)
        assertEquals(listOf(user), parsed.users)
        assertEquals(listOf(calendar), parsed.calendars)
        assertEquals(listOf(type), parsed.eventTypes)
    }

    @Test
    fun `une entrée de configuration mal formée est ignorée`() {
        val broken = EventMapper.userEvent(AppUser("u-1", "Papa", "papa@gmail.com")).apply {
            extendedProperties.private = extendedProperties.private - "userId"
        }
        val badColor = EventMapper.calendarDefEvent(AppCalendar("c@group", "Papa", "rouge"))
        val parsed = EventMapper.parseConfig(listOf(broken, badColor, Event()))
        assertTrue(parsed.users.isEmpty())
        assertEquals(EventMapper.DEFAULT_COLOR, parsed.calendars.single().color)
        assertNull(parsed.meta)
    }

    @Test
    fun `type propre à un calendrier, code et zone scolaire relus à l'identique`() {
        val type = EventType("t-2", "Garde", "#F5A9A1", active = true, code = "🏠", calendarId = "c@group", shade = 1)
        val meta = ConfigMeta("Famille", "hol@group", null, true, schoolZone = "B")
        val parsed = EventMapper.parseConfig(listOf(EventMapper.eventTypeEvent(type), EventMapper.metaEvent(meta)))
        assertEquals(listOf(type), parsed.eventTypes)
        assertEquals(meta, parsed.meta)
    }

    @Test
    fun `des vacances scolaires relues gardent leur nature et leur zone`() {
        val holiday = Holiday("Vacances de la Toussaint", LocalDate.of(2026, 10, 17), LocalDate.of(2026, 11, 1), HolidaySource.SCHOOL, zone = "A")
        val read = EventMapper.toCollectiveHoliday(EventMapper.collectiveHolidayEvent(holiday).setId("fps1"))!!
        assertEquals(holiday.copy(googleEventId = "fps1"), read)
    }

    @Test
    fun `un congé collectif couvre plusieurs jours`() {
        val holiday = Holiday("Fermeture été", LocalDate.of(2026, 8, 3), LocalDate.of(2026, 8, 21), HolidaySource.COLLECTIVE)
        val read = EventMapper.toCollectiveHoliday(EventMapper.collectiveHolidayEvent(holiday).setId("h1"))!!
        assertEquals(holiday.copy(googleEventId = "h1"), read)
    }

    @Test
    fun `les observances de l'agenda public sont écartées`() {
        val start = EventDateTime().setDate(DateTime("2026-05-01"))
        val end = EventDateTime().setDate(DateTime("2026-05-02"))
        val ferie = Event().setSummary("Fête du Travail").setDescription("Jour férié").setStart(start).setEnd(end)
        val observance = Event().setSummary("Fête des mères").setDescription("Observance\nPour masquer…").setStart(start).setEnd(end)
        assertEquals(LocalDate.of(2026, 5, 1), EventMapper.toPublicHoliday(ferie)!!.endInclusive)
        assertNull(EventMapper.toPublicHoliday(observance))
    }

    @Test
    fun `le nom de famille se lit dans le titre de l'agenda de config, ancien ou nouveau`() {
        assertEquals("FamilyPlanner – Martin – Léa", EventMapper.calendarTitle("Martin", "Léa"))
        val title = EventMapper.calendarTitle("Dupont – Durand", EventMapper.CONFIG_CALENDAR_NAME)
        assertEquals("Dupont – Durand", EventMapper.familyNameFromConfigTitle(title))
        assertEquals("Martin", EventMapper.familyNameFromConfigTitle("FamilyPlanner – Martin (config)"))
        assertEquals("Agenda renommé", EventMapper.familyNameFromConfigTitle("Agenda renommé"))
    }
}
