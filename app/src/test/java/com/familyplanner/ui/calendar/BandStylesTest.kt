package com.familyplanner.ui.calendar

import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.model.AppConfig
import com.familyplanner.data.model.ConfigMeta
import com.familyplanner.data.model.EventType
import com.familyplanner.ui.common.contentColorFor
import com.familyplanner.ui.common.parseColor
import org.junit.Assert.assertEquals
import org.junit.Test

class BandStylesTest {

    @Test
    fun `même couleur et même code que le calcul fait case par case`() {
        val config = AppConfig(
            "c", ConfigMeta("F", "h", null, true), emptyList(),
            listOf(AppCalendar("papa", "Papa", "#EA4335")),
            listOf(
                EventType("g", "Congé", "#FBBC05", true, "C"),
                EventType("p", "Garde", "#000000", true, "G", calendarId = "papa", shade = 1),
                EventType("t", "Télétravail", "#4285F4", true)
            )
        )
        val styles = bandStylesOf(config)
        config.eventTypes.forEach { type ->
            val color = parseColor(config.colorOf(type))
            assertEquals(BandStyle(color, contentColorFor(color), type.displayCode), styles[type.typeId])
        }
    }

    @Test
    fun `à identifiant égal, le premier type l'emporte comme typeById`() {
        val config = AppConfig(
            "c", ConfigMeta("F", "h", null, true), emptyList(), emptyList(),
            listOf(EventType("x", "Premier", "#FBBC05", true, "P"), EventType("x", "Second", "#4285F4", true, "S"))
        )
        assertEquals("P", bandStylesOf(config).getValue("x").code)
    }
}
