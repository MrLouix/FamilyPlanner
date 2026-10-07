package com.familyplanner

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.Surface
import com.familyplanner.navigation.AppRoot
import com.familyplanner.ui.theme.FamilyPlannerTheme
import dagger.hilt.android.AndroidEntryPoint

/** Activité unique : tout l'affichage est en Compose. */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Bord à bord sur toutes les versions (imposé par Android à partir de targetSdk 35)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            FamilyPlannerTheme {
                Surface { AppRoot() }
            }
        }
    }
}
