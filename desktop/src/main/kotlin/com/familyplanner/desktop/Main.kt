package com.familyplanner.desktop

import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.familyplanner.navigation.AppRoot
import com.familyplanner.ui.theme.FamilyPlannerTheme

fun main() {
    val graph = DesktopAppGraph.create()
    application {
        val backDispatcher = remember { BackDispatcher() }
        // Fenêtre au format d'un téléphone : les écrans sont ceux de l'application Android.
        val windowState = rememberWindowState(size = DpSize(460.dp, 860.dp))
        Window(
            onCloseRequest = ::exitApplication,
            title = "Family planner",
            state = windowState,
            onPreviewKeyEvent = { event ->
                event.key == Key.Escape && event.type == KeyEventType.KeyDown && backDispatcher.onBack()
            }
        ) {
            LaunchedEffect(Unit) { graph.networkMonitor.start() }
            DesktopApp(graph.viewModelFactory, backDispatcher)
        }
    }
}

/** Racine commune à l'application et aux tests : mêmes écrans que sur Android ([AppRoot]). */
@Composable
fun DesktopApp(viewModelFactory: ViewModelProvider.Factory, backDispatcher: BackDispatcher = remember { BackDispatcher() }) {
    val owner = remember {
        object : ViewModelStoreOwner {
            override val viewModelStore = ViewModelStore()
        }
    }
    CompositionLocalProvider(
        LocalViewModelStoreOwner provides owner,
        LocalViewModelFactory provides viewModelFactory,
        LocalBackDispatcher provides backDispatcher
    ) {
        FamilyPlannerTheme {
            Surface { AppRoot() }
        }
    }
}
