package com.familyplanner

import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.Surface
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.familyplanner.data.session.AuthState
import com.familyplanner.navigation.AppRoot
import com.familyplanner.ui.auth.AuthViewModel
import com.familyplanner.ui.theme.FamilyPlannerTheme
import dagger.hilt.android.AndroidEntryPoint

/** Activité unique : tout l'affichage est en Compose. */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    /** Même instance que celle d'[AppRoot] (portée de l'activité). */
    private val authViewModel: AuthViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        // Le logo reste affiché pendant la connexion silencieuse, borné pour ne jamais paraître
        // figé si le réseau est lent : l'écran « Connexion… » prend alors le relais.
        val splashStart = SystemClock.uptimeMillis()
        installSplashScreen().setKeepOnScreenCondition {
            authViewModel.state.value == AuthState.Loading &&
                SystemClock.uptimeMillis() - splashStart < MAX_SPLASH_MS
        }
        // Bord à bord sur toutes les versions (imposé par Android à partir de targetSdk 35)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            FamilyPlannerTheme {
                Surface { AppRoot() }
            }
        }
    }

    private companion object {
        const val MAX_SPLASH_MS = 5_000L
    }
}
