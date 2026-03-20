package com.familyplanner.ui.admin

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.hilt.navigation.compose.hiltViewModel
import com.familyplanner.data.model.AppCalendar
import kotlinx.coroutines.launch

/**
 * CalendarManagementScreen — Gestion des agendas applicatifs FamilyPlanner.
 *
 * Fonctionnalités :
 * - Liste tous les calendriers applicatifs (CALENDAR_DEF depuis FamilyPlanner_Config).
 * - Affiche les membres qui ont accès à chaque calendrier.
 * - Renommer un calendrier (mise à jour Google Calendar + CALENDAR_DEF).
 * - Supprimer un calendrier avec confirmation (supprime l'agenda Google + CALENDAR_DEF + ACL_RULE).
 *
 * **Note :** Les agendas techniques FamilyPlanner_Config et FamilyPlanner_Holidays
 * sont affichés en lecture seule (non modifiables via cette interface).
 *
 * Communique avec [AdminViewModel] qui orchestre [ConfigRepository] et [GoogleCalendarRepository].
 *
 * @param onNavigateBack  Callback de retour vers AdminScreen.
 * @param viewModel       AdminViewModel partagé.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarManagementScreen(
    onNavigateBack: () -> Unit = {},
    viewModel: AdminViewModel = hiltViewModel()
) {
    val uiState           by viewModel.uiState.collectAsState()
    val snackbarHostState  = remember { SnackbarHostState() }
    val sheetState         = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope              = rememberCoroutineScope()

    // Calendrier sélectionné pour renommage
    var renameCalendar     by remember { mutableStateOf<AppCalendar?>(null) }
    // Calendrier sélectionné pour suppression
    var deleteCalendar     by remember { mutableStateOf<AppCalendar?>(null) }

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
                        "Gestion des calendriers",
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

            val calendars = uiState.config?.calendars ?: emptyList()
            val users     = uiState.config?.users     ?: emptyList()
            val aclRules  = uiState.config?.aclRules  ?: emptyList()

            // Info sur les agendas techniques (lecture seule)
            Surface(
                color    = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                shape    = MaterialTheme.shapes.small
            ) {
                Text(
                    text  = "ℹ️ Les agendas FamilyPlanner_Config et FamilyPlanner_Holidays sont gérés automatiquement.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(12.dp)
                )
            }

            if (calendars.isEmpty() && !uiState.isLoading) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement   = Arrangement.Center,
                    horizontalAlignment   = Alignment.CenterHorizontally
                ) {
                    Icon(
                        Icons.Default.CalendarMonth,
                        contentDescription = null,
                        modifier = Modifier.size(64.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "Aucun calendrier applicatif.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Créez des calendriers via le wizard de configuration.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(calendars, key = { it.calendarId }) { calendar ->
                        // Compter les membres ayant accès à ce calendrier
                        val memberCount = aclRules.count { it.calendarId == calendar.calendarId }
                        val memberNames = aclRules
                            .filter { it.calendarId == calendar.calendarId }
                            .mapNotNull { rule -> users.firstOrNull { it.userId == rule.userId }?.displayName }
                            .joinToString(", ")

                        CalendarListItem(
                            calendar    = calendar,
                            memberCount = memberCount,
                            memberNames = memberNames.ifBlank { "Aucun membre" },
                            onRename    = { renameCalendar = calendar },
                            onDelete    = { deleteCalendar = calendar }
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    // -----------------------------------------------------------------------
    // Bottom Sheet — Renommage
    // -----------------------------------------------------------------------
    renameCalendar?.let { calendar ->
        ModalBottomSheet(
            sheetState       = sheetState,
            onDismissRequest = { renameCalendar = null }
        ) {
            RenameCalendarForm(
                currentName = calendar.name,
                onRename    = { newName ->
                    viewModel.renameCalendar(calendar.calendarId, newName)
                    scope.launch { sheetState.hide() }.invokeOnCompletion { renameCalendar = null }
                },
                onDismiss   = {
                    scope.launch { sheetState.hide() }.invokeOnCompletion { renameCalendar = null }
                }
            )
        }
    }

    // -----------------------------------------------------------------------
    // Dialog — Confirmation de suppression
    // -----------------------------------------------------------------------
    deleteCalendar?.let { calendar ->
        val memberCount = uiState.config?.aclRules?.count { it.calendarId == calendar.calendarId } ?: 0
        AlertDialog(
            onDismissRequest = { deleteCalendar = null },
            icon  = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Supprimer le calendrier ?") },
            text  = {
                Column {
                    Text("\"${calendar.name}\" sera supprimé définitivement :")
                    Spacer(Modifier.height(8.dp))
                    BulletText("L'agenda Google Calendar sera supprimé")
                    BulletText("Tous les événements de cet agenda seront perdus")
                    BulletText("$memberCount accès partagé(s) seront révoqués")
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "⚠️ Cette action est irréversible.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteCalendar(calendar.calendarId)
                        deleteCalendar = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) { Text("Supprimer définitivement") }
            },
            dismissButton = {
                TextButton(onClick = { deleteCalendar = null }) { Text("Annuler") }
            }
        )
    }
}

// =============================================================================
// CalendarListItem
// =============================================================================

@Composable
private fun CalendarListItem(
    calendar: AppCalendar,
    memberCount: Int,
    memberNames: String,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val dotColor = try {
        Color(android.graphics.Color.parseColor(calendar.color))
    } catch (e: Exception) {
        MaterialTheme.colorScheme.primary
    }

    ListItem(
        headlineContent = {
            Text(calendar.name, style = MaterialTheme.typography.bodyLarge)
        },
        supportingContent = {
            Column {
                Text(
                    "$memberCount membre(s)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                if (memberCount > 0) {
                    Text(
                        memberNames,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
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
                IconButton(onClick = onRename) {
                    Icon(
                        Icons.Default.DriveFileRenameOutline,
                        "Renommer",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, "Supprimer", tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    )
}

// =============================================================================
// RenameCalendarForm
// =============================================================================

@Composable
private fun RenameCalendarForm(
    currentName: String,
    onRename: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var newName by remember { mutableStateOf(currentName) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            "Renommer le calendrier",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
        )

        OutlinedTextField(
            value         = newName,
            onValueChange = { newName = it },
            label         = { Text("Nouveau nom") },
            modifier      = Modifier.fillMaxWidth(),
            singleLine    = true
        )

        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            androidx.compose.material3.OutlinedButton(
                onClick  = onDismiss,
                modifier = Modifier.weight(1f)
            ) { Text("Annuler") }
            Button(
                onClick  = { onRename(newName) },
                modifier = Modifier.weight(1f),
                enabled  = newName.isNotBlank() && newName != currentName
            ) { Text("Renommer") }
        }
    }
}

// =============================================================================
// Helper
// =============================================================================

@Composable
private fun BulletText(text: String) {
    Row {
        Text("• ", style = MaterialTheme.typography.bodySmall)
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}
