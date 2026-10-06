package com.familyplanner.ui.event

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.model.AppEvent
import com.familyplanner.data.model.EventCategory
import com.familyplanner.data.model.EventType
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * EventEditBottomSheet — Formulaire Material 3 pour créer ou modifier un événement.
 *
 * Modes de fonctionnement :
 * - **Création** ([EventEditMode.Create]) : tap sur un jour vide du calendrier.
 *   Le formulaire est vide, la date est fixée.
 * - **Modification** ([EventEditMode.Edit]) : tap "Modifier" depuis EventDetailSheet.
 *   Le formulaire est pré-rempli avec les données de l'événement.
 *
 * Contenu :
 * - Titre contextuel ("Nouvel événement" / "Modifier l'événement")
 * - Date (non modifiable — affichage seul)
 * - Sélecteur de calendrier (FilterChips horizontaux)
 * - Sélecteur de type de journée (FilterChips groupés par catégorie)
 * - Champ note (OutlinedTextField optionnel)
 * - Bouton Enregistrer + indicateur de chargement
 *
 * @param mode              Mode Create ou Edit, avec données contextuelles.
 * @param loggedUserId      UUID de l'utilisateur connecté (pour createdBy).
 * @param snackbarHostState Snackbar pour les messages d'erreur.
 * @param onDismiss         Callback de fermeture du sheet.
 * @param onEventSaved      Callback appelé après succès (création/modification). Reçoit l'événement résultant.
 * @param viewModel         ViewModel injecté via Hilt.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EventEditBottomSheet(
    mode: EventEditMode,
    loggedUserId: String,
    snackbarHostState: SnackbarHostState,
    onDismiss: () -> Unit,
    onEventSaved: (AppEvent) -> Unit,
    viewModel: EventEditViewModel = hiltViewModel()
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scrollState = rememberScrollState()

    // Collecte des StateFlows
    val uiState          by viewModel.uiState.collectAsState()
    val availableCalendars by viewModel.availableCalendars.collectAsState()
    val availableTypes   by viewModel.availableEventTypes.collectAsState()
    val selectedCalendar by viewModel.selectedCalendar.collectAsState()
    val selectedType     by viewModel.selectedEventType.collectAsState()
    val noteText         by viewModel.noteText.collectAsState()
    val targetDate       by viewModel.targetDate.collectAsState()

    // Initialisation du ViewModel au premier affichage (ou quand le mode change)
    LaunchedEffect(mode) {
        viewModel.initializeFor(mode, loggedUserId)
    }

    // Gestion des états asynchrones → callback / snackbar
    LaunchedEffect(uiState) {
        when (uiState) {
            is EventEditUiState.Success -> {
                onEventSaved((uiState as EventEditUiState.Success).createdOrUpdatedEvent)
                onDismiss()
            }
            is EventEditUiState.Error -> {
                snackbarHostState.showSnackbar((uiState as EventEditUiState.Error).message)
                viewModel.resetError()
            }
            else -> Unit
        }
    }

    // Titre contextuel
    val sheetTitle = when (mode) {
        is EventEditMode.Create -> "Nouvel événement"
        is EventEditMode.Edit   -> "Modifier l'événement"
    }

    // =========================================================================
    // Modal Bottom Sheet
    // =========================================================================
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(scrollState)
        ) {
            // =================================================================
            // En-tête : Titre + Bouton fermeture
            // =================================================================
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = sheetTitle,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold
                    ),
                    modifier = Modifier.weight(1f)
                )

                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Fermer"
                    )
                }
            }

            HorizontalDivider()

            // =================================================================
            // Corps du formulaire — Material 3 avec spacing cohérent
            // =================================================================
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {

                // ── Chargement initial ─────────────────────────────────────────
                if (uiState is EventEditUiState.LoadingConfig) {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                    return@Column
                }

                // ── Date (non modifiable) ──────────────────────────────────────
                targetDate?.let { date ->
                    val dateFormatted = date.format(
                        DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.FRENCH)
                    ).replaceFirstChar { it.uppercase() }

                    FormSection(title = "Date") {
                        Text(
                            text = dateFormatted,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontWeight = FontWeight.Medium
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // ── Sélecteur de calendrier ────────────────────────────────────
                FormSection(title = "Calendrier *") {
                    CalendarSelector(
                        calendars        = availableCalendars,
                        selectedCalendar = selectedCalendar,
                        onCalendarSelected = { viewModel.selectCalendar(it) }
                    )
                }

                // ── Sélecteur de type de journée ───────────────────────────────
                FormSection(title = "Type de journée *") {
                    EventTypeSelector(
                        eventTypes        = availableTypes,
                        selectedEventType = selectedType,
                        onTypeSelected    = { viewModel.selectEventType(it) }
                    )
                }

                // ── Champ note (optionnel) ─────────────────────────────────────
                FormSection(title = "Note (optionnel)") {
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { viewModel.onNoteChanged(it) },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Ajouter une note...") },
                        minLines = 3,
                        maxLines = 6,
                        enabled = uiState !is EventEditUiState.Saving
                    )
                }

                // ── Bouton Enregistrer (taille min 48dp conforme Material 3) ─────────────────────────────────────────
                Button(
                    onClick = { viewModel.submitForm() },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    enabled = uiState !is EventEditUiState.Saving &&
                            uiState !is EventEditUiState.LoadingConfig
                ) {
                    AnimatedVisibility(
                        visible = uiState is EventEditUiState.Saving,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )
                    }

                    AnimatedVisibility(
                        visible = uiState !is EventEditUiState.Saving,
                        enter = fadeIn(),
                        exit = fadeOut()
                    ) {
                        Text(
                            text = when (mode) {
                                is EventEditMode.Create -> "Créer l'événement"
                                is EventEditMode.Edit   -> "Enregistrer les modifications"
                            },
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

// =============================================================================
// Composants internes du formulaire
// =============================================================================

/**
 * Section de formulaire avec titre + contenu.
 *
 * @param title    Titre de la section.
 * @param content  Contenu Composable de la section.
 */
@Composable
private fun FormSection(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        )
        content()
    }
}

// ---------------------------------------------------------------------------
// CalendarSelector — FilterChips horizontaux
// ---------------------------------------------------------------------------

/**
 * Sélecteur de calendrier via FilterChips (scroll horizontal).
 *
 * Chaque chip représente un [AppCalendar] avec une pastille de couleur.
 * Les chips ont une taille min de 48dp conforme Material 3 guidelines.
 *
 * @param calendars          Liste des calendriers disponibles.
 * @param selectedCalendar   Calendrier actuellement sélectionné (null si aucun).
 * @param onCalendarSelected Appelé quand l'utilisateur sélectionne un calendrier.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CalendarSelector(
    calendars: List<AppCalendar>,
    selectedCalendar: AppCalendar?,
    onCalendarSelected: (AppCalendar) -> Unit
) {
    if (calendars.isEmpty()) {
        Text(
            text = "Aucun calendrier disponible",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error
        )
        return
    }

    // FlowRow pour affichage responsif des chips sélecteur calendrier
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        calendars.forEach { calendar ->
            val isSelected = calendar.calendarId == selectedCalendar?.calendarId
            val calendarColor = runCatching {
                Color(android.graphics.Color.parseColor(calendar.color))
            }.getOrElse { MaterialTheme.colorScheme.primary }

            FilterChip(
                selected = isSelected,
                onClick = { onCalendarSelected(calendar) },
                label = { Text(calendar.name) },
                leadingIcon = {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(calendarColor)
                    )
                },
                trailingIcon = if (isSelected) {
                    {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                } else null,
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = calendarColor.copy(alpha = 0.15f),
                    selectedLabelColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }
    }
}

// ---------------------------------------------------------------------------
// EventTypeSelector — FilterChips groupés par catégorie
// ---------------------------------------------------------------------------

/**
 * Sélecteur de type de journée.
 *
 * Les types actifs sont groupés par [EventCategory] (WORK, LEAVE, HOLIDAY, CUSTOM).
 * Chaque type est représenté par un FilterChip (>48dp conforme Material 3).
 * Arrangement cohérent : espacement 12.dp entre catégories, 8.dp au sein des groupes.
 *
 * @param eventTypes       Liste des types de journée actifs.
 * @param selectedEventType Type actuellement sélectionné (null si aucun).
 * @param onTypeSelected   Appelé quand l'utilisateur sélectionne un type.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EventTypeSelector(
    eventTypes: List<EventType>,
    selectedEventType: EventType?,
    onTypeSelected: (EventType) -> Unit
) {
    if (eventTypes.isEmpty()) {
        Text(
            text = "Aucun type de journée disponible",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error
        )
        return
    }

    // Groupement par catégorie, dans l'ordre logique (WORK → LEAVE → HOLIDAY → CUSTOM)
    val categoryOrder = listOf(
        EventCategory.WORK,
        EventCategory.LEAVE,
        EventCategory.HOLIDAY,
        EventCategory.CUSTOM
    )

    val categoryLabels = mapOf(
        EventCategory.WORK    to "Travail",
        EventCategory.LEAVE   to "Congés",
        EventCategory.HOLIDAY to "Jours fériés",
        EventCategory.CUSTOM  to "Personnalisé"
    )

    val grouped = eventTypes.groupBy { it.category }

    // Colonne principale avec groupes catégorisés
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        categoryOrder.forEach { category ->
            val typesInCategory = grouped[category] ?: return@forEach

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                // Sous-titre de catégorie
                Text(
                    text = categoryLabels[category] ?: category.name,
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Medium
                    )
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    typesInCategory.forEach { eventType ->
                        val isSelected = eventType.typeId == selectedEventType?.typeId
                        val typeColor = runCatching {
                            Color(android.graphics.Color.parseColor(eventType.color))
                        }.getOrElse { MaterialTheme.colorScheme.primary }

                        FilterChip(
                            selected = isSelected,
                            onClick = { onTypeSelected(eventType) },
                            label = { Text(eventType.label) },
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(typeColor)
                                )
                            },
                            trailingIcon = if (isSelected) {
                                {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            } else null,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = typeColor.copy(alpha = 0.15f),
                                selectedLabelColor = MaterialTheme.colorScheme.onSurface
                            )
                        )
                    }
                }
            }
        }
    }
}
