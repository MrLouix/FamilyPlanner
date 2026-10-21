package com.familyplanner.desktop

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.CreationExtras
import com.familyplanner.AppLog
import com.familyplanner.data.model.AppConfig
import com.familyplanner.data.model.AppUser
import com.familyplanner.data.model.CalendarRole
import com.familyplanner.data.model.ConfigMeta
import com.familyplanner.data.model.Session
import com.familyplanner.data.repository.GoogleIdentity
import com.familyplanner.data.session.AuthState
import com.familyplanner.platform.UiContext
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class DesktopAppGraphTest {

    @get:Rule
    val folder = TemporaryFolder()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    /** Classes compilées de l'application annotées `@HiltViewModel`. */
    private fun hiltViewModels(): List<Class<*>> {
        val root = File(checkNotNull(AppLog::class.java.protectionDomain.codeSource.location).toURI())
        return root.walkTopDown()
            .filter { it.isFile && it.extension == "class" && it.path.contains("com${File.separator}familyplanner${File.separator}ui") }
            .map { root.toPath().relativize(it.toPath()).toString().removeSuffix(".class").replace(File.separatorChar, '.') }
            .map { Class.forName(it, false, javaClass.classLoader) }
            .filter { it.isAnnotationPresent(HiltViewModel::class.java) }
            .toList()
    }

    @Test
    fun `chaque ViewModel @HiltViewModel est construit par le graphe du bureau`() {
        val viewModels = hiltViewModels()
        assertTrue("ViewModels introuvables : $viewModels", viewModels.size >= 7)
        val factory = testGraph(folder.root).viewModelFactory
        viewModels.forEach { type ->
            @Suppress("UNCHECKED_CAST")
            val created = factory.create((type as Class<ViewModel>).kotlin, CreationExtras.Empty)
            assertTrue(type.name, type.isInstance(created))
        }
    }

    @Test
    fun `démarrage sans réseau : dernière session connue, en lecture seule`() = runTest {
        val papa = AppUser("u1", "Papa", "papa@gmail.com")
        val config = AppConfig("config", ConfigMeta("Famille", "holidays", null, true), listOf(papa), emptyList(), emptyList())
        val session = Session(papa, true, mapOf("a" to CalendarRole.OWNER))
        val oauth = FakeOAuthClient(stored = GoogleIdentity("papa@gmail.com", "Papa")).apply { networkDown = true }
        val graph = testGraph(folder.root, oauth, online = false)
        graph.cache.saveSession(config, session)

        graph.session.start(UiContext)

        assertEquals(AuthState.Ready(session, offline = true), graph.session.state.value)
        assertEquals(config, graph.session.config.value)
    }

    @Test
    fun `démarrage sans compte mémorisé : écran de connexion`() = runTest {
        val graph = testGraph(folder.root, FakeOAuthClient(stored = null))
        graph.session.start(UiContext)
        assertEquals(AuthState.Idle, graph.session.state.value)
    }

    @Test
    fun `déconnexion : préférences et cache effacés`() = runTest {
        val graph = testGraph(folder.root, FakeOAuthClient(stored = GoogleIdentity("papa@gmail.com", "Papa")))
        graph.preferences.setConfigCalendarId("config")
        graph.session.signOut()
        assertEquals(AuthState.Idle, graph.session.state.value)
        assertEquals(null, graph.preferences.configCalendarId())
        assertNull(graph.tokenHolder.token)
    }

    @Test
    fun `dossier des données selon le système`() {
        assertEquals(
            File("C:\\Users\\papa\\AppData\\Local", "FamilyPlanner"),
            appDataDir("Windows 11", { if (it == "LOCALAPPDATA") "C:\\Users\\papa\\AppData\\Local" else null }, "C:\\Users\\papa")
        )
        assertEquals(File("/Users/papa/Library/Application Support/FamilyPlanner"), appDataDir("Mac OS X", { null }, "/Users/papa"))
        assertEquals(File("/home/papa/.local/share/familyplanner"), appDataDir("Linux", { null }, "/home/papa"))
    }
}
