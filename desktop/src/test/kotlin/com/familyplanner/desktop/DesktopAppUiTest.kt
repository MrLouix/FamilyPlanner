package com.familyplanner.desktop

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Les écrans partagés avec Android s'affichent et réagissent dans la fenêtre du bureau. */
@OptIn(ExperimentalTestApi::class)
class DesktopAppUiTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun ComposeUiTest.shows(text: String, substring: Boolean = false) =
        onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun `écran de connexion, puis erreur si le client OAuth manque`() = runComposeUiTest {
        val graph = testGraph(folder.root, FakeOAuthClient(isConfigured = false))
        setContent { DesktopApp(graph.viewModelFactory) }

        waitUntil(timeoutMillis = 5_000) { shows("Se connecter avec Google") }
        onNodeWithText("Se connecter avec Google").performClick()
        waitUntil(timeoutMillis = 5_000) { shows("Client OAuth de bureau absent", substring = true) }
    }
}
