package com.familyplanner.ui.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.familyplanner.data.model.EventCategory
import com.familyplanner.data.model.EventType
import kotlinx.coroutines.launch

/**
 * EventTypeManagementScreen — CRUD des types de journée FamilyPlanner.
 *
 * Fonctionnalités :
 * - Liste tous les types de journée (actifs et inactifs).
 * - Créer un nouveau type (label, couleur, catégorie).
 * - Modifier un type existant (label, couleur, catégorie, état actif/inactif).
 * - Suppression sécurisée : vérifie l'absence d'événements avant de supprimer.
 *   Si des événements existent → message d'avertissement + option "Forcer la suppression".
 *
 * Communique avec [AdminViewModel] qui orchestred [ConfigRepository] et [GoogleCalendarRepository].
 *
 * @param currentUserId   UUID de l'utilisateur connecté (admin), pour la création des types.
 * @param onNavigateBack  Callback de retour vers AdminScreen.
 * @param viewModel       AdminViewModel partagé.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventTypeManagementScreen(
    currentUserId: String = "",
    onNavigateBack: () -> Unit = {},
    viewModel: AdminViewModel = hiltViewModel()
) {
    val uiState           by viewModel.uiState.collectAsState()
    val snackbarHostState  = remember { SnackbarHostState() }
    val sheetState         = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope              = rememberCoroutineScope()

    var showAddSheet       by remember { mutableStateOf(false) }
    var editEventType      by remember { mutableStateOf<EventType?>(null) }
    // Suppression — (typeId, label, force)
    var deleteTarget       by remember { mutableStateOf<Triple<String, String, Boolean>?>(null) }

    LaunchedEffect(uiState.errorMessage) {
        uiState.errorMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearError()
        }
    }
    LaunchedEffect(uiState.successMessage) {
        uiState.successMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearSuccess()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "Types de journée",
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
                actions = {
                    IconButton(onClick = { showAddSheet = true }) {
                        Icon(
                            Icons.Default.Add,
                            contentDescription = "Ajouter un type",
                            tint = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor             = MaterialTheme.colorScheme.primary,
                    titleContentColor          = MaterialTheme.colorScheme.onPrimary,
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
            if (uiState.isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            val eventTypes = uiState.config?.eventTypes ?: emptyList()

            if (eventTypes.isEmpty() && !uiState.isLoading) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement   = Arrangement.Center,
                    horizontalAlignment   = Alignment.CenterHorizontally
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.List,
                        contentDescription = null,
                        modifier = Modifier.size(64.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "Aucun type de journée configuré.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { showAddSheet = true }) {
                        Icon(Icons.Default.Add, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Créer un type")
                    }
                }
            } else {
                // Regrouper par catégorie pour une meilleure lisibilité
                val grouped = eventTypes.groupBy { it.category }
                LazyColumn(modifier = Modifier.weight(1f)) {
                    EventCategory.values().forEach { category ->
                        val typesInCategory = grouped[category] ?: return@forEach
                        item(key = "header_${category.name}") {
                            Surface(
                                color    = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text     = categoryLabel(category),
                                    style    = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color    = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                )
                            }
                        }
                        items(typesInCategory, key = { it.typeId }) { eventType ->
                            EventTypeListItem(
                                eventType = eventType,
                                onEdit    = { editEventType = eventType },
                                onDelete  = { deleteTarget = Triple(eventType.typeId, eventType.label, false) }
                            )
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }

    // -----------------------------------------------------------------------
    // Bottom Sheet — Ajout d'un type
    // -----------------------------------------------------------------------
    if (showAddSheet) {
        ModalBottomSheet(
            sheetState       = sheetState,
            onDismissRequest = { showAddSheet = false }
        ) {
            EventTypeForm(
                title     = "Créer un type de journée",
                eventType = null,
                onSave    = { label, color, category, active ->
                    viewModel.addEventType(label, color, category, currentUserId)
                    scope.launch { sheetState.hide() }.invokeOnCompletion { showAddSheet = false }
                },
                onDismiss = {
                    scope.launch { sheetState.hide() }.invokeOnCompletion { showAddSheet = false }
                }
            )
        }
    }

    // -----------------------------------------------------------------------
    // Bottom Sheet — Modification d'un type
    // -----------------------------------------------------------------------
    editEventType?.let { eventType ->
        ModalBottomSheet(
            sheetState       = sheetState,
            onDismissRequest = { editEventType = null }
        ) {
            EventTypeForm(
                title     = "Modifier \"${eventType.label}\"",
                eventType = eventType,
                onSave    = { label, color, category, active ->
                    viewModel.updateEventType(
                        eventType.copy(label = label, color = color, category = category, active = active)
                    )
                    scope.launch { sheetState.hide() }.invokeOnCompletion { editEventType = null }
                },
                onDismiss = {
                    scope.launch { sheetState.hide() }.invokeOnCompletion { editEventType = null }
                }
            )
        }
    }

    // -----------------------------------------------------------------------
    // Dialog — Suppression sécurisée
    // -----------------------------------------------------------------------
    deleteTarget?.let { (typeId, label, force) ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            icon  = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
            title = { Text(if (force) "Forcer la suppression ?" else "Supprimer ce type ?") },
            text  = {
                Column {
                    if (force) {
                        Text(
                            "⚠️ Des événements utilisent ce type. Forcer la suppression ne " +
                            "supprimera pas ces événements — ils perdront simplement leur type.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    } else {
                        Text(
                            "Le type \"$label\" sera supprimé de la configuration. " +
                            "Les événements déjà créés avec ce type ne seront pas affectés.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Cette action est irréversible.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Button(
                        onClick = {
                            viewModel.deleteEventTypeSafe(typeId, force = force)
                            deleteTarget = null
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (force) "Forcer la suppression" else "Supprimer")
                    }

                    // Si pas encore en mode force → proposer la force après refus automatique
                    if (!force) {
                        OutlinedButton(
                            onClick  = { deleteTarget = Triple(typeId, label, true) },
                            modifier = Modifier.fillMaxWidth(),
                            colors   = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            )
                        ) {
                            Text("Forcer la suppression (même si utilisé)")
                        }
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Annuler") }
            }
        )
    }
}

// =============================================================================
// EventTypeListItem
// =============================================================================

@Composable
private fun EventTypeListItem(
    eventType: EventType,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val dotColor = try {
        Color(android.graphics.Color.parseColor(eventType.color))
    } catch (e: Exception) {
        MaterialTheme.colorScheme.primary
    }

    ListItem(
        headlineContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text  = eventType.label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (eventType.active) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!eventType.active) {
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = MaterialTheme.shapes.small
                    ) {
                        Text(
                            "inactif",
                            style    = MaterialTheme.typography.labelSmall,
                            color    = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        },
        supportingContent = { Text(categoryLabel(eventType.category)) },
        leadingContent = {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
        },
        trailingContent = {
            Row {
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, "Modifier", tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, "Supprimer", tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    )
}

// =============================================================================
// EventTypeForm — Formulaire création / modification
// =============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EventTypeForm(
    title: String,
    eventType: EventType?,
    onSave: (String, String, EventCategory, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var label    by remember { mutableStateOf(eventType?.label    ?: "") }
    var color    by remember { mutableStateOf(eventType?.color    ?: "#4285F4") }
    var category by remember { mutableStateOf(eventType?.category ?: EventCategory.WORK) }
    var active   by remember { mutableStateOf(eventType?.active   ?: true) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))

        OutlinedTextField(
            value         = label,
            onValueChange = { label = it },
            label         = { Text("Libellé") },
            placeholder   = { Text("ex. Matin travail") },
            modifier      = Modifier.fillMaxWidth(),
            singleLine    = true
        )

        // Sélecteur de couleur
        Column {
            Text(
                "Couleur",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            EventTypeColorPicker(selectedColor = color, onColorSelected = { color = it })
        }

        // Dropdown catégorie
        CategoryDropdown(selected = category, onSelected = { category = it })

        // Switch actif/inactif (visible uniquement en mode édition)
        if (eventType != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Actif", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Les types inactifs n'apparaissent pas dans la saisie d'événements",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = active, onCheckedChange = { active = it })
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                Text("Annuler")
            }
            Button(
                onClick  = { onSave(label, color, category, active) },
                modifier = Modifier.weight(1f),
                enabled  = label.isNotBlank()
            ) {
                Text(if (eventType == null) "Créer" else "Enregistrer")
            }
        }
    }
}

// =============================================================================
// EventTypeColorPicker
// =============================================================================

@Composable
private fun EventTypeColorPicker(
    selectedColor: String,
    onColorSelected: (String) -> Unit
) {
    val palette = listOf(
        "#4285F4", "#34A853", "#EA4335", "#FBBC05",
        "#9C27B0", "#FF5722", "#607D8B", "#009688",
        "#E91E63", "#FF9800", "#795548", "#00BCD4"
    )

    // 2 lignes de 6 couleurs
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        palette.chunked(6).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { hex ->
                    val color = try {
                        Color(android.graphics.Color.parseColor(hex))
                    } catch (e: Exception) {
                        MaterialTheme.colorScheme.primary
                    }
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(color)
                            .then(
                                if (hex == selectedColor) {
                                    Modifier.border(3.dp, MaterialTheme.colorScheme.onBackground, CircleShape)
                                } else Modifier
                            )
                            .clickable { onColorSelected(hex) }
                    )
                }
            }
        }
    }
}

// =============================================================================
// CategoryDropdown
// =============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryDropdown(
    selected: EventCategory,
    onSelected: (EventCategory) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded         = expanded,
        onExpandedChange = { expanded = it }
    ) {
        OutlinedTextField(
            value         = categoryLabel(selected),
            onValueChange = {},
            readOnly      = true,
            label         = { Text("Catégorie") },
            trailingIcon  = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier      = Modifier.fillMaxWidth().menuAnchor()
        )
        ExposedDropdownMenu(
            expanded         = expanded,
            onDismissRequest = { expanded = false }
        ) {
            EventCategory.values().forEach { cat ->
                DropdownMenuItem(
                    text    = { Text(categoryLabel(cat)) },
                    onClick = {
                        onSelected(cat)
                        expanded = false
                    }
                )
            }
        }
    }
}

// =============================================================================
// Helper
// =============================================================================

internal fun categoryLabel(category: EventCategory): String = when (category) {
    EventCategory.WORK    -> "Travail"
    EventCategory.LEAVE   -> "Congé"
    EventCategory.HOLIDAY -> "Jour férié"
    EventCategory.CUSTOM  -> "Personnalisé"
}
