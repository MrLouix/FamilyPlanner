package com.familyplanner.data.google

import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.model.AppUser
import com.familyplanner.data.model.ConfigMeta
import com.familyplanner.data.model.EventType
import com.familyplanner.data.model.Holiday
import com.familyplanner.data.model.HolidaySource
import com.google.api.client.json.gson.GsonFactory
import com.google.api.services.calendar.model.Event
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/**
 * Les événements construits par [EventMapper] passent par `clone()` (copie profonde par
 * réflexion du client Google) puis par la sérialisation JSON avant l'envoi. Une collection Kotlin
 * immuable (`emptyList()`) y faisait échouer l'enregistrement sans requête HTTP.
 */
class EventSerializationTest {

    private val json = GsonFactory.getDefaultInstance()

    private val events: List<Event> = listOf(
        EventMapper.metaEvent(ConfigMeta("Famille", "hol@group", EventMapper.DEFAULT_PUBLIC_HOLIDAYS_CAL_ID, false)),
        EventMapper.userEvent(AppUser("3f2b8c1e-9a4d-4e6f-8b7a-1c2d3e4f5a6b", "Papa", "papa@gmail.com")),
        EventMapper.calendarDefEvent(AppCalendar("c@group", "Papa", "#4285F4")),
        EventMapper.eventTypeEvent(EventType("t-1", "Télétravail", "#34A853", active = true)),
        EventMapper.dayEvent(LocalDate.of(2026, 10, 1), "t-1", "Télétravail", "note", "u1"),
        EventMapper.collectiveHolidayEvent(Holiday("Été", LocalDate.of(2026, 8, 3), LocalDate.of(2026, 8, 21), HolidaySource.COLLECTIVE))
    )

    @Test
    fun `chaque événement se clone et se sérialise`() {
        events.forEach { event ->
            val copy = event.clone().setId("fpcopie")
            val parsed = json.fromString(json.toString(copy), Event::class.java)
            assertEquals(event.extendedProperties.private, parsed.extendedProperties.private)
            assertEquals(event.start.date, parsed.start.date)
            assertEquals(false, parsed.reminders.useDefault)
        }
    }
}
