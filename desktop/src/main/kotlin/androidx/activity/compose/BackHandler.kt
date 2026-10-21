package androidx.activity.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.familyplanner.desktop.LocalBackDispatcher

/**
 * Équivalent bureau du geste retour d'Android, même signature : la touche Échap appelle le
 * dernier gestionnaire actif (voir [com.familyplanner.desktop.BackDispatcher]).
 */
@Composable
fun BackHandler(enabled: Boolean = true, onBack: () -> Unit) {
    val dispatcher = LocalBackDispatcher.current
    val currentOnBack by rememberUpdatedState(onBack)
    val handler = remember { { currentOnBack() } }
    DisposableEffect(dispatcher, enabled, handler) {
        if (enabled) dispatcher.register(handler)
        onDispose { dispatcher.unregister(handler) }
    }
}
