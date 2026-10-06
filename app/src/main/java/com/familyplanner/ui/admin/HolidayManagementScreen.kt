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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * HolidayManagementScreen — Gestion des jours fériés dans FamilyPlanner_Holidays.
 *
 * Fonctionnalités :
 * - Liste tous les jours fériés enregistrés dans l'agenda Google FamilyPlanner_Holidays
 *   (triés par date, plage : -1 an / +2 ans).
 * - Ajouter un jour férié : saisie du libellé + sélection de date via DatePicker.
 * - Supprimer un jour férié avec confirmation (supprime l'événement Google Calendar).
 *
 * Les jours fériés sont des événements all-day dans FamilyPlanner_Holidays avec le note = libellé.
 *
 * Communique avec [AdminViewModel] qui orchestre [ConfigRepository] et [GoogleCalendarRepository].
 *
 * @param currentUserId   UUID de l'utilisateur connecté (admin), pour la création.
 * @param onNavigateBack  Callback de retour vers AdminScreen.
 * @param viewModel       AdminViewModel partagé.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HolidayManagementScreen(
    currentUserId: String = "",
    onNavigateBack: () -> Unit = {},
    viewModel: AdminViewModel = hiltViewModel()
) {
    val uiState           by viewModel.uiState.collectAsState()
    val snackbarHostState  = remember { SnackbarHostState() }
    val sheetState         = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope              = rememberCoroutineScope()

    var showAddSheet       by remember { mutableStateOf(false) }
    var deleteTarget       by remember { mutableStateOf<HolidayEntry?>(null) }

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
                        "Jours fériés",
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
                            contentDescription = "Ajouter un jour férié",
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

            // Alerte si l'agenda Holidays est introuvable
            if (uiState.holidaysCalendarId == null && !uiState.isLoading) {
                Surface(
                    color    = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    shape    = MaterialTheme.shapes.small
                ) {
                    Text(
                        text  = "⚠️ L'agenda FamilyPlanner_Holidays est introuvable. " +
                            "Vérifiez que le wizard de configuration a été complété.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            val holidays = uiState.holidays

            if (holidays.isEmpty() && !uiState.isLoading) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement   = Arrangement.Center,
                    horizontalAlignment   = Alignment.CenterHorizontally
                ) {
                    Icon(
                        Icons.Default.DateRange,
                        contentDescription = null,
                        modifier = Modifier.size(64.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "Aucun jour férié enregistré.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Ajoutez les jours fériés applicables à votre groupe.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick  = { showAddSheet = true },
                        enabled  = uiState.holidaysCalendarId != null
                    ) {
                        Icon(Icons.Default.Add, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Ajouter un jour férié")
                    }
                }
            } else {
                // Regrouper par année
                val grouped = holidays.groupBy { it.date.year }
                LazyColumn(modifier = Modifier.weight(1f)) {
                    grouped.forEach { (year, entries) ->
                        item(key = "year_$year") {
                            Surface(
                                color    = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text     = year.toString(),
                                    style    = MaterialTheme.typography.labelLarge.copy(
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color    = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                )
                            }
                        }
                        items(entries, key = { it.googleEventId }) { holiday ->
                            HolidayListItem(
                                holiday  = holiday,
                                onDelete = { deleteTarget = holiday }
                            )
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }

    // -----------------------------------------------------------------------
    // Bottom Sheet — Ajout d'un jour férié
    // -----------------------------------------------------------------------
    if (showAddSheet) {
        ModalBottomSheet(
            sheetState       = sheetState,
            onDismissRequest = { showAddSheet = false }
        ) {
            AddHolidayForm(
                onAdd = { label, date ->
                    viewModel.addHoliday(label, date, currentUserId)
                    scope.launch { sheetState.hide() }.invokeOnCompletion { showAddSheet = false }
                },
                onDismiss = {
                    scope.launch { sheetState.hide() }.invokeOnCompletion { showAddSheet = false }
                }
            )
        }
    }

    // -----------------------------------------------------------------------
    // Dialog — Confirmation de suppression
    // -----------------------------------------------------------------------
    deleteTarget?.let { holiday ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            icon  = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Supprimer ce jour férié ?") },
            text  = {
                Text(
                    "\"${holiday.label}\" du ${formatDate(holiday.date)} sera supprimé de " +
                    "FamilyPlanner_Holidays."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteHoliday(holiday.googleEventId, holiday.label)
                        deleteTarget = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) { Text("Supprimer") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Annuler") }
            }
        )
    }
}

// =============================================================================
// HolidayListItem
// =============================================================================

@Composable
private fun HolidayListItem(
    holiday: HolidayEntry,
    onDelete: () -> Unit
) {
    val isToday  = holiday.date == LocalDate.now()
    val isPast   = holiday.date.isBefore(LocalDate.now())

    ListItem(
        headlineContent = {
            Text(
                text  = holiday.label,
                style = MaterialTheme.typography.bodyLarge,
                color = when {
                    isToday -> MaterialTheme.colorScheme.primary
                    isPast  -> MaterialTheme.colorScheme.onSurfaceVariant
                    else    -> MaterialTheme.colorScheme.onSurface
                }
            )
        },
        supportingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text  = formatDate(holiday.date),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (isToday) {
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = MaterialTheme.shapes.small
                    ) {
                        Text(
                            "Aujourd'hui",
                            style    = MaterialTheme.typography.labelSmall,
                            color    = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        },
        leadingContent = {
            // Afficher le jour du mois comme badge
            Surface(
                color  = if (isPast) MaterialTheme.colorScheme.surfaceVariant
                         else MaterialTheme.colorScheme.primaryContainer,
                shape  = MaterialTheme.shapes.small,
                modifier = Modifier.size(40.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text  = holiday.date.dayOfMonth.toString(),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (isPast) MaterialTheme.colorScheme.onSurfaceVariant
                                else MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text  = holiday.date.month.getDisplayName(
                            java.time.format.TextStyle.SHORT,
                            java.util.Locale.getDefault()
                        ).uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isPast) MaterialTheme.colorScheme.onSurfaceVariant
                                else MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        },
        trailingContent = {
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.Delete, "Supprimer", tint = MaterialTheme.colorScheme.error)
            }
        }
    )
}

// =============================================================================
// AddHolidayForm
// =============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddHolidayForm(
    onAdd: (String, LocalDate) -> Unit,
    onDismiss: () -> Unit
) {
    var label           by remember { mutableStateOf("") }
    var selectedDate    by remember { mutableStateOf<LocalDate?>(null) }
    var showDatePicker  by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            "Ajouter un jour férié",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
        )

        OutlinedTextField(
            value         = label,
            onValueChange = { label = it },
            label         = { Text("Libellé") },
            placeholder   = { Text("ex. Noël, 1er mai…") },
            modifier      = Modifier.fillMaxWidth(),
            singleLine    = true
        )

        // Sélecteur de date
        OutlinedTextField(
            value         = selectedDate?.let { formatDate(it) } ?: "",
            onValueChange = {},
            readOnly      = true,
            label         = { Text("Date") },
            placeholder   = { Text("Sélectionner une date") },
            trailingIcon  = {
                IconButton(onClick = { showDatePicker = true }) {
                    Icon(Icons.Default.DateRange, "Choisir une date")
                }
            },
            modifier      = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                Text("Annuler")
            }
            Button(
                onClick  = {
                    val date = selectedDate
                    if (date != null) onAdd(label, date)
                },
                modifier = Modifier.weight(1f),
                enabled  = label.isNotBlank() && selectedDate != null
            ) {
                Text("Ajouter")
            }
        }
    }

    // DatePickerDialog Material 3
    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = selectedDate
                ?.atStartOfDay(ZoneId.systemDefault())
                ?.toInstant()
                ?.toEpochMilli()
                ?: System.currentTimeMillis()
        )

        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            selectedDate = Instant.ofEpochMilli(millis)
                                .atZone(ZoneId.systemDefault())
                                .toLocalDate()
                        }
                        showDatePicker = false
                    }
                ) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Annuler") }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

// =============================================================================
// Helper
// =============================================================================

private fun formatDate(date: LocalDate): String {
    return date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG))
}
