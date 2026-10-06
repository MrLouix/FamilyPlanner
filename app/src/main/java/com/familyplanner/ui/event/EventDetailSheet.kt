package com.familyplanner.ui.event

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.familyplanner.data.model.AppEvent
import com.familyplanner.data.model.AclRole
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * EventDetailSheet — Bottom Sheet Material 3 de fiche détail d'un événement.
 *
 * Fonctionnalités :
 * - En-tête coloré avec la couleur du type de journée.
 * - Affichage de la date, calendrier, type de journée, auteur.
 * - Note éditable inline (OutlinedTextField) avec boutons Annuler/Enregistrer.
 * - Boutons d'action selon les droits (écriture) : Modifier, Supprimer.
 * - Dialog de confirmation pour la suppression.
 * - Snackbar pour les erreurs/confirmations.
 *
 * @param event              L'AppEvent à afficher (reçu depuis MonthlyCalendarScreen).
 * @param userRole           Rôle de l'utilisateur connecté (pour l'affichage des boutons d'action).
 * @param snackbarHostState  SnackbarHostState pour afficher les messages d'état.
 * @param onDismiss          Callback appelé quand le sheet est fermé.
 * @param onEditRequest      Callback pour ouvrir EventEditBottomSheet.
 * @param onEventDeleted     Callback appelé après suppression réussie (rafraîchit le calendrier).
 * @param viewModel          ViewModel injecté via Hilt.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventDetailSheet(
    event: AppEvent,
    userRole: AclRole = AclRole.WRITER,
    snackbarHostState: SnackbarHostState,
    onDismiss: () -> Unit,
    onEditRequest: (AppEvent) -> Unit,
    onEventDeleted: () -> Unit,
    viewModel: EventDetailViewModel = hiltViewModel()
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // Collecte des StateFlows
    val appEvent       by viewModel.event.collectAsState()
    val eventType      by viewModel.eventType.collectAsState()
    val calendar       by viewModel.calendar.collectAsState()
    val createdByUser  by viewModel.createdByUser.collectAsState()
    val isEditingNote  by viewModel.isEditingNote.collectAsState()
    val noteText       by viewModel.noteText.collectAsState()
    val uiState        by viewModel.uiState.collectAsState()
    val showDeleteConfirmation by viewModel.showDeleteConfirmation.collectAsState()

    // Chargement initial de l'événement dans le ViewModel
    LaunchedEffect(event.googleEventId) {
        viewModel.loadEvent(event)
    }

    // Gestion des états asynchrones → snackbar / fermeture du sheet
    LaunchedEffect(uiState) {
        when (uiState) {
            is EventDetailUiState.NoteSaved -> {
                snackbarHostState.showSnackbar("Note enregistrée ✓")
                viewModel.resetUiState()
            }
            is EventDetailUiState.Deleted -> {
                onEventDeleted()
                onDismiss()
            }
            is EventDetailUiState.Error -> {
                snackbarHostState.showSnackbar((uiState as EventDetailUiState.Error).message)
                viewModel.resetUiState()
            }
            else -> Unit
        }
    }

    // Couleur du type de journée (hex → Color)
    val headerColor = eventType?.color?.let {
        runCatching { Color(android.graphics.Color.parseColor(it)) }.getOrElse {
            MaterialTheme.colorScheme.primary
        }
    } ?: MaterialTheme.colorScheme.primary

    // Vérification des droits d'écriture
    val canWrite = userRole == AclRole.WRITER || userRole == AclRole.ADMIN

    // =========================================================================
    // Modal Bottom Sheet — Material 3 avec structure Surface cohérente
    // =========================================================================
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            // =================================================================
            // En-tête coloré (Surface implicite avec Box + background)
            // =================================================================
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        color = headerColor,
                        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
                    )
                    .padding(horizontal = 20.dp, vertical = 16.dp)
            ) {
                // Bouton fermeture (croix)
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.TopEnd)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Fermer",
                        tint = Color.White
                    )
                }

                Column(modifier = Modifier.padding(end = 40.dp)) {
                    // Date complète formatée
                    val dateFormatted = appEvent?.date?.let {
                        val formatter = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.FRENCH)
                        it.format(formatter).replaceFirstChar { c -> c.uppercase() }
                    } ?: ""

                    Text(
                        text = dateFormatted,
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    // Nom du type de journée
                    if (eventType != null) {
                        Text(
                            text = eventType!!.label,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                color = Color.White.copy(alpha = 0.9f)
                            )
                        )
                    }
                }
            }

            // =================================================================
            // Corps de la fiche — Surface implicite avec padding cohérent
            // =================================================================
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {

                // --- Calendrier ---
                if (calendar != null) {
                    DetailRow(
                        icon = {
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(
                                        runCatching {
                                            Color(android.graphics.Color.parseColor(calendar!!.color))
                                        }.getOrElse { MaterialTheme.colorScheme.primary }
                                    )
                            )
                        },
                        label = calendar!!.name
                    )
                }

                // --- Type de journée + catégorie ---
                if (eventType != null) {
                    DetailRow(
                        icon = {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(headerColor)
                            )
                        },
                        label = "${eventType!!.label} · ${eventType!!.category.name.lowercase().replaceFirstChar { it.uppercase() }}"
                    )
                }

                // --- Créé par ---
                if (createdByUser != null) {
                    DetailRow(
                        icon = {
                            Icon(
                                imageVector = Icons.Default.Person,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        label = "Créé par ${createdByUser!!.displayName}"
                    )
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                // =============================================================
                // Section Note — Édition inline avec transitions animées
                // =============================================================
                NoteSection(
                    noteText          = noteText,
                    isEditing         = isEditingNote,
                    isSaving          = uiState is EventDetailUiState.Saving,
                    canWrite          = canWrite,
                    onStartEdit       = { viewModel.startEditingNote() },
                    onNoteChanged     = { viewModel.onNoteChanged(it) },
                    onSave            = { viewModel.saveNote(noteText) },
                    onCancel          = { viewModel.cancelEditingNote() }
                )

                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

                // =============================================================
                // Boutons d'action (droits requis : writer ou admin)
                // Taille min 48dp pour accessibilité Material 3
                // =============================================================
                if (canWrite) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Bouton Modifier l'événement (Material 3 OutlinedButton ~48dp)
                        OutlinedButton(
                            onClick = { appEvent?.let { onEditRequest(it) } },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Modifier")
                        }

                        // Bouton Supprimer (Material 3 Button ~48dp)
                        Button(
                            onClick = { viewModel.requestDeleteConfirmation() },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error
                            ),
                            enabled = uiState !is EventDetailUiState.Deleting,
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp)
                        ) {
                            if (uiState is EventDetailUiState.Deleting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Supprimer")
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // =========================================================================
    // Dialog de confirmation de suppression
    // =========================================================================
    if (showDeleteConfirmation) {
        AlertDialog(
            onDismissRequest = { viewModel.cancelDelete() },
            title = { Text("Supprimer l'événement ?") },
            text = {
                val dateFormatted = appEvent?.date?.let {
                    val formatter = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRENCH)
                    it.format(formatter)
                } ?: ""
                Text("L'événement du $dateFormatted sera supprimé définitivement.")
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.deleteEvent() },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text("Supprimer")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.cancelDelete() }) {
                    Text("Annuler")
                }
            }
        )
    }
}

// =============================================================================
// Composant — Section Note (affichage + édition inline)
// =============================================================================

/**
 * Section Note de la fiche détail.
 *
 * États :
 * - **Lecture** : affiche la note ou "(aucune note)" + bouton "Modifier la note" (si droits).
 * - **Édition** : OutlinedTextField pré-rempli + boutons [Annuler] / [Enregistrer].
 *
 * @param noteText       Texte courant de la note (affiché ou édité).
 * @param isEditing      true si le mode édition est actif.
 * @param isSaving       true pendant la sauvegarde (désactive les boutons).
 * @param canWrite       true si l'utilisateur a le droit d'éditer.
 * @param onStartEdit    Appelé quand l'utilisateur clique "Modifier la note".
 * @param onNoteChanged  Appelé à chaque frappe dans le TextField.
 * @param onSave         Appelé quand l'utilisateur confirme la sauvegarde.
 * @param onCancel       Appelé quand l'utilisateur annule l'édition.
 */
@Composable
private fun NoteSection(
    noteText: String,
    isEditing: Boolean,
    isSaving: Boolean,
    canWrite: Boolean,
    onStartEdit: () -> Unit,
    onNoteChanged: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Note",
            style = MaterialTheme.typography.labelMedium.copy(
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Bold
            )
        )

        AnimatedVisibility(
            visible = !isEditing,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Affichage de la note (ou message vide)
                Text(
                    text = noteText.ifEmpty { "(aucune note)" },
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontStyle = if (noteText.isEmpty()) FontStyle.Italic else FontStyle.Normal,
                        color = if (noteText.isEmpty()) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        }
                    )
                )

                // Bouton d'édition (si droits)
                if (canWrite) {
                    TextButton(
                        onClick = onStartEdit,
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (noteText.isEmpty()) "Ajouter une note" else "Modifier la note",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = isEditing,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // Champ texte éditable (Material 3 OutlinedTextField)
                OutlinedTextField(
                    value = noteText,
                    onValueChange = onNoteChanged,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Note") },
                    placeholder = { Text("Ajouter une note...") },
                    minLines = 3,
                    maxLines = 6,
                    enabled = !isSaving
                )

                // Boutons Annuler / Enregistrer
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                ) {
                    TextButton(
                        onClick = onCancel,
                        enabled = !isSaving
                    ) {
                        Text("Annuler")
                    }

                    Button(
                        onClick = onSave,
                        enabled = !isSaving
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = Color.White,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text("Enregistrer")
                        }
                    }
                }
            }
        }
    }
}

// =============================================================================
// Composant utilitaire — Ligne de détail avec icône
// =============================================================================

/**
 * Ligne de détail avec icône à gauche et label à droite.
 */
@Composable
private fun DetailRow(
    icon: @Composable () -> Unit,
    label: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        icon()
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
