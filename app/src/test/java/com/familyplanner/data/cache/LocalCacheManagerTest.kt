package com.familyplanner.data.cache

import com.familyplanner.data.model.AppConfig
import com.familyplanner.data.model.AppEvent
import com.familyplanner.data.model.AppUser
import com.familyplanner.data.model.CalendarRole
import com.familyplanner.data.model.ConfigMeta
import com.familyplanner.data.model.Session
import dagger.Lazy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

class LocalCacheManagerTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val user = AppUser("u1", "Papa", "papa@gmail.com")
    private val config = AppConfig("config", ConfigMeta("Famille", "holidays", null, true), listOf(user), emptyList(), emptyList())
    private val session = Session(user, true, mapOf("a" to CalendarRole.OWNER))
    private val october = YearMonth.of(2026, 10)

    private fun cache(dir: File = File(folder.root, "cache")) = LocalCacheManager(Lazy { dir })

    @Test
    fun `le dossier n'est créé qu'au premier accès`() = runTest {
        val dir = File(folder.root, "cache")
        val cache = cache(dir)
        assertFalse(dir.exists())
        cache.saveSession(config, session)
        assertTrue(dir.isDirectory)
    }

    @Test
    fun `session et mois relus par une nouvelle instance`() = runTest {
        val event = AppEvent("e1", "a", LocalDate.of(2026, 10, 5), "t", "", "u1", Instant.EPOCH, "etag")
        cache().saveSession(config, session)
        cache().saveMonth(october, mapOf("a" to listOf(event)), emptyList())

        val reloaded = cache()
        assertEquals(config to session, reloaded.loadSession())
        assertEquals(listOf(event), reloaded.loadMonth(october)?.events?.get("a"))
        assertNull(reloaded.loadMonth(october.plusMonths(1)))
    }

    @Test
    fun `purge garde le mois courant et le suivant, efface les mois anciens`() = runTest {
        val cache = cache()
        cache.saveMonth(october, emptyMap(), emptyList())
        cache.saveMonth(october.plusMonths(1), emptyMap(), emptyList())
        cache.saveMonth(october.minusMonths(1), emptyMap(), emptyList())
        // Mois illisible : supprimé
        File(folder.root, "cache/month-2026-01.json").writeText("{")

        cache.purge(today = october)

        assertNotNull(cache.loadMonth(october))
        assertNotNull(cache.loadMonth(october.plusMonths(1)))
        // Enregistré à l'instant : conservé (rétention de 30 jours)
        assertNotNull(cache.loadMonth(october.minusMonths(1)))
        assertFalse(File(folder.root, "cache/month-2026-01.json").exists())
    }

    @Test
    fun `clear efface tout`() = runTest {
        val cache = cache()
        cache.saveSession(config, session)
        cache.saveMonth(october, emptyMap(), emptyList())
        cache.clear()
        assertNull(cache.loadSession())
        assertNull(cache.loadMonth(october))
    }
}
