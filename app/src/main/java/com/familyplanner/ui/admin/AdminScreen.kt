package com.familyplanner.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel

/**
 * AdminScreen — Tableau de bord principal de l'interface d'administration.
 *
 * Affiche quatre tuiles d'accès rapide aux sections d'administration :
 * - 👥 Utilisateurs
 * - 🗓 Calendriers
 * - 🏷 Types de journée
 * - 📅 Jours fériés
 *
 * Chaque tuile affiche un compteur en temps réel basé sur la config chargée.
 *
 * @param onNavigateBack           Callback de navigation vers l'écran précédent.
 * @param onNavigateToUsers        Callback vers UserManagementScreen.
 * @param onNavigateToCalendars    Callback vers CalendarManagementScreen.
 * @param onNavigateToEventTypes   Callback vers EventTypeManagementScreen.
 * @param onNavigateToHolidays     Callback vers HolidayManagementScreen.
 * @param viewModel                AdminViewModel partagé entre les écrans admin.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminScreen(
    onNavigateBack: () -> Unit = {},
    onNavigateToUsers: () -> Unit = {},
    onNavigateToCalendars: () -> Unit = {},
    onNavigateToEventTypes: () -> Unit = {},
    onNavigateToHolidays: () -> Unit = {},
    viewModel: AdminViewModel = hiltViewModel()
) {
    val uiState          by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    // Afficher les erreurs via Snackbar
    LaunchedEffect(uiState.errorMessage) {
        uiState.errorMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearError()
        }
    }
    LaunchedEffect(uiState.successMessage) {
        uiState.successMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearSuccess()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Administration",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Retour",
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor      = MaterialTheme.colorScheme.primary,
                    titleContentColor   = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // Barre de chargement
            if (uiState.isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            // Contenu scrollable avec spacing cohérent 16.dp (standard Material 3)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // En-tête — Surface Material 3 pour l'introduction
                Surface(
                    color  = MaterialTheme.colorScheme.surfaceVariant,
                    shape  = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text  = "⚙️ Panneau d'administration",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Text(
                            text  = "Gérez les utilisateurs, les agendas et la configuration de FamilyPlanner.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Tuile Utilisateurs
                AdminSectionCard(
                    icon        = Icons.Default.Person,
                    title       = "Utilisateurs",
                    description = "Ajouter, supprimer et gérer les rôles",
                    badge       = uiState.config?.users?.size?.let { "$it membre(s)" },
                    onClick     = onNavigateToUsers
                )

                // Tuile Calendriers
                AdminSectionCard(
                    icon        = Icons.Default.DateRange,
                    title       = "Calendriers",
                    description = "Renommer et supprimer les agendas applicatifs",
                    badge       = uiState.config?.calendars?.size?.let { "$it agenda(s)" },
                    onClick     = onNavigateToCalendars
                )

                // Tuile Types de journée
                AdminSectionCard(
                    icon        = Icons.AutoMirrored.Filled.List,
                    title       = "Types de journée",
                    description = "Créer, modifier et supprimer les types d'événements",
                    badge       = uiState.config?.eventTypes?.count { it.active }?.let { "$it type(s) actif(s)" },
                    onClick     = onNavigateToEventTypes
                )

                // Tuile Jours fériés
                AdminSectionCard(
                    icon        = Icons.Default.Star,
                    title       = "Jours fériés",
                    description = "Gérer les jours fériés dans FamilyPlanner_Holidays",
                    badge       = uiState.holidays.size.let { "$it jour(s) férié(s)" },
                    onClick     = onNavigateToHolidays
                )
            }
        }
    }
}

// =============================================================================
// AdminSectionCard
// =============================================================================

/**
 * Tuile d'accès rapide à une section de l'administration.
 *
 * Composant Material 3 Card avec :
 * - Icône en container coloré (48×48dp pour accessibilité)
 * - Titre + description + compteur en badge
 * - Chevron chevron droit pour indiquer navigabilité
 *
 * @param icon         Icône Material illustrant la section.
 * @param title        Titre de la section.
 * @param description  Description courte de la section.
 * @param badge        Compteur dynamique (ex. "3 membres"). null si non disponible.
 * @param onClick      Callback de navigation vers la section (taille min 48dp).
 */
@Composable
private fun AdminSectionCard(
    icon: ImageVector,
    title: String,
    description: String,
    badge: String?,
    onClick: () -> Unit
) {
    // Card Material 3 — Surface cliquable avec elevation
    Card(
        onClick   = onClick,
        modifier  = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        colors    = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Icône dans un container coloré — taille 48×48dp (Material 3 minTouchTarget)
            Surface(
                shape  = MaterialTheme.shapes.medium,
                color  = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint     = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp)
                )
            }

            // Textes et compteur badge — espacement cohérent 8.dp
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text  = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.SemiBold
                    )
                )
                Text(
                    text  = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                // Badge compteur dynamique — Surface Material 3
                badge?.let { count ->
                    Surface(
                        color  = MaterialTheme.colorScheme.secondaryContainer,
                        shape  = MaterialTheme.shapes.small
                    ) {
                        Text(
                            text     = count,
                            style    = MaterialTheme.typography.labelSmall,
                            color    = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Chevron droit
            Icon(
                imageVector        = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint               = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier           = Modifier.size(20.dp)
            )
        }
    }
}
