package com.familyplanner.desktop

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackDispatcherTest {

    @Test
    fun `le dernier gestionnaire enregistré est appelé`() {
        val dispatcher = BackDispatcher()
        val calls = mutableListOf<String>()
        val first = { calls += "first"; Unit }
        val second = { calls += "second"; Unit }
        assertFalse(dispatcher.onBack())
        dispatcher.register(first)
        dispatcher.register(second)
        assertTrue(dispatcher.onBack())
        dispatcher.unregister(second)
        dispatcher.onBack()
        assertEquals(listOf("second", "first"), calls)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `BackHandler n'agit que lorsqu'il est actif`() = runComposeUiTest {
        val dispatcher = BackDispatcher()
        var enabled by mutableStateOf(false)
        var backs = 0
        setContent {
            CompositionLocalProvider(LocalBackDispatcher provides dispatcher) {
                BackHandler(enabled = enabled) { backs++ }
            }
        }
        waitForIdle()
        assertFalse(dispatcher.onBack())
        enabled = true
        waitForIdle()
        assertTrue(dispatcher.onBack())
        assertEquals(1, backs)
    }
}
