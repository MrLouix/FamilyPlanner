package com.familyplanner

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.familyplanner.ui.theme.FamilyPlannerTheme
import dagger.hilt.android.AndroidEntryPoint

/** Activité unique. Réécriture v3 en cours : l'interface arrive à l'étape 2. */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            FamilyPlannerTheme {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("FamilyPlanner – réécriture v3 en cours")
                }
            }
        }
    }
}
