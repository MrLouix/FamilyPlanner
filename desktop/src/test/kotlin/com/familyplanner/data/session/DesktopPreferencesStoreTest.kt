package com.familyplanner.data.session

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DesktopPreferencesStoreTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val file get() = File(folder.root, "prefs/preferences.json")

    @Test
    fun `valeurs relues après redémarrage`() = runTest {
        PreferencesStore(file).apply {
            setConfigCalendarId("config@group.calendar.google.com")
            setHiddenCalendars(setOf("a", "b"))
        }
        val reloaded = PreferencesStore(file)
        assertEquals("config@group.calendar.google.com", reloaded.configCalendarId())
        assertEquals(setOf("a", "b"), reloaded.hiddenCalendars.first())
    }

    @Test
    fun `changement de famille et déconnexion effacent tout`() = runTest {
        val prefs = PreferencesStore(file)
        prefs.setConfigCalendarId("config")
        prefs.setHiddenCalendars(setOf("a"))
        prefs.clearFamily()
        assertNull(prefs.configCalendarId())
        assertEquals(emptySet<String>(), prefs.hiddenCalendars.first())

        prefs.setConfigCalendarId("config")
        prefs.clear()
        assertNull(PreferencesStore(file).configCalendarId())
    }

    @Test
    fun `fichier absent ou illisible : valeurs par défaut`() = runTest {
        assertNull(PreferencesStore(file).configCalendarId())
        file.parentFile.mkdirs()
        file.writeText("pas du JSON")
        val prefs = PreferencesStore(file)
        assertNull(prefs.configCalendarId())
        assertEquals(emptySet<String>(), prefs.hiddenCalendars.first())
        prefs.setConfigCalendarId("config")
        assertEquals("config", PreferencesStore(file).configCalendarId())
    }
}
