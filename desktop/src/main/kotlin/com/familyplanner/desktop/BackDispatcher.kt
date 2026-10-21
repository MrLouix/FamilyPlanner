package com.familyplanner.desktop

import androidx.compose.runtime.staticCompositionLocalOf

/** Geste retour du bureau (touche Échap) : le dernier gestionnaire enregistré est appelé. */
class BackDispatcher {
    private val handlers = mutableListOf<() -> Unit>()

    fun register(handler: () -> Unit) {
        handlers.remove(handler)
        handlers.add(handler)
    }

    fun unregister(handler: () -> Unit) {
        handlers.remove(handler)
    }

    /** `true` si un gestionnaire a traité le retour. */
    fun onBack(): Boolean {
        val handler = handlers.lastOrNull() ?: return false
        handler()
        return true
    }
}

val LocalBackDispatcher = staticCompositionLocalOf { BackDispatcher() }
