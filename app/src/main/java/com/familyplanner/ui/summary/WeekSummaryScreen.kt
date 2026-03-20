package com.familyplanner.ui.summary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * WeekSummaryScreen — Résumé hebdomadaire des événements FamilyPlanner.
 *
 * **État actuel : Stub / placeholder avec structure Material 3**
 *
 * Cet écran sera implémenté dans une prochaine itération.
 * Il affichera un résumé visuel des 7 prochains jours :
 * - Présence/absence de chaque membre de la famille par jour
 * - Types de journée (travail, congé, férié...)
 * - Navigation semaine par semaine (swipe horizontal)
 *
 * Structure :
 * - Scaffold Material 3 avec TopAppBar personnalisée
 * - Contenu centré avec spacing cohérent 16.dp
 * - Support du thème sombre via MaterialTheme.colorScheme
 *
 * @param onNavigateBack  Callback de retour vers MonthlyCalendarScreen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeekSummaryScreen(
    onNavigateBack: () -> Unit = {}
) {
    // Scaffold Material 3 — structure complète avec TopAppBar et SnackbarHost optionnel
    Scaffold(
        topBar = {
            // TopAppBar Material 3 avec couleurs du thème
            TopAppBar(
                title = {
                    Text(
                        text = "Résumé de la semaine",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector        = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Retour",
                            tint               = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor                   = MaterialTheme.colorScheme.primary,
                    titleContentColor                = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor       = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { paddingValues ->
        // Contenu principal centré avec surface implicite
        Box(
            modifier          = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentAlignment  = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.padding(horizontal = 20.dp)
            ) {
                // Emoji représentatif — grande taille (displayMedium)
                Text(
                    text  = "📅",
                    style = MaterialTheme.typography.displayMedium
                )

                // Titre — headlineSmall avec accent sur le thème
                Text(
                    text      = "Résumé hebdomadaire",
                    style     = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Bold
                    ),
                    color     = MaterialTheme.colorScheme.onBackground
                )

                // Description détaillée — bodyMedium avec couleur secondaire
                Text(
                    text      = "Fonctionnalité à venir.\n\nAffichera les 7 prochains jours\navec le planning de chaque membre\net les types de journée assignés.",
                    style     = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color     = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
