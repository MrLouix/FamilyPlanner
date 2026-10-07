package com.familyplanner.ui.day

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import com.familyplanner.data.google.EventMapper
import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.model.AppConfig
import com.familyplanner.data.model.AppEvent
import com.familyplanner.data.model.HolidaySource
import com.familyplanner.data.planning.MonthData
import com.familyplanner.ui.common.ColorDot
import com.familyplanner.ui.common.contentColorFor
import com.familyplanner.ui.common.parseColor
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val HEADER_FORMAT = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.FRENCH)
private val UPDATED_FORMAT = DateTimeFormatter.ofPattern("dd/MM", Locale.FRENCH)

/**
 * Feuille du jour (§9.2) : une ligne par calendrier visible, dans l'ordre de la grille. Une ligne
 * d'un calendrier en écriture se déplie en mode édition.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DaySheet(
    viewModel: DaySheetViewModel,
    config: AppConfig,
    calendars: List<AppCalendar>,
    monthData: MonthData?,
    offline: Boolean
) {
    val state by viewModel.state.collectAsState()
    val date = state.date ?: return
    var confirmDiscard by remember { mutableStateOf(false) }
    val dirty by rememberUpdatedState(state.edit?.isDirty == true)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        // Fermeture avec une modification non enregistrée : on demande confirmation.
        confirmValueChange = { value -> if (value == SheetValue.Hidden && dirty) { confirmDiscard = true; false } else true }
    )

    ModalBottomSheet(onDismissRequest = { if (dirty) confirmDiscard = true else viewModel.close() }, sheetState = sheetState) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(date.format(HEADER_FORMAT).replaceFirstChar { it.titlecase(Locale.FRENCH) }, style = MaterialTheme.typography.titleLarge)
            monthData?.holidaysOn(date)?.forEach { holiday ->
                Text(
                    (if (holiday.source == HolidaySource.PUBLIC) "Jour férié : " else "Congé collectif : ") + holiday.label,
                    color = MaterialTheme.colorScheme.tertiary
                )
            }
            if (offline) Text("Hors ligne : consultation uniquement.", style = MaterialTheme.typography.bodySmall)
            state.message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (monthData == null) Text("Chargement…")
            HorizontalDivider()

            calendars.forEach { calendar ->
                val event = monthData?.event(calendar.googleCalendarId, date)
                val failed = monthData?.failedCalendars?.contains(calendar.googleCalendarId) == true
                val edit = state.edit?.takeIf { it.googleCalendarId == calendar.googleCalendarId }
                val canWrite = viewModel.canWrite(calendar.googleCalendarId) && !failed && monthData != null
                if (edit != null) {
                    EditRow(calendar, edit, config, saving = state.savingCalendarId == calendar.googleCalendarId, viewModel)
                } else {
                    ReadRow(
                        calendar, event, config, failed, canWrite,
                        enabled = state.edit == null && state.savingCalendarId == null,
                        onClick = { viewModel.startEdit(calendar.googleCalendarId) }
                    )
                }
                HorizontalDivider()
            }
            Spacer(Modifier.size(16.dp))
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Abandonner la modification ?") },
            text = { Text("La saisie en cours n'est pas enregistrée.") },
            confirmButton = { TextButton(onClick = { confirmDiscard = false; viewModel.close() }) { Text("Abandonner") } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Continuer la saisie") } }
        )
    }

    state.conflict?.let { conflict ->
        val author = config.userById(conflict.current.updatedBy)?.displayName ?: "Un autre membre"
        val type = config.typeById(conflict.current.typeId)?.label ?: "Type inconnu"
        AlertDialog(
            onDismissRequest = viewModel::resolveConflictKeep,
            title = { Text("Jour modifié entre-temps") },
            text = { Text("$author a modifié ce jour entre-temps : $type.") },
            confirmButton = { TextButton(onClick = viewModel::resolveConflictReplace) { Text("Remplacer par mon choix") } },
            dismissButton = { TextButton(onClick = viewModel::resolveConflictKeep) { Text("Garder") } }
        )
    }
}

@Composable
private fun CalendarName(calendar: AppCalendar) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        ColorDot(calendar.color, size = 12)
        Spacer(Modifier.width(8.dp))
        Text(calendar.name, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
fun TypePill(label: String, color: Color) {
    Text(
        label,
        color = contentColorFor(color),
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.background(color, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

@Composable
private fun ReadRow(
    calendar: AppCalendar, event: AppEvent?, config: AppConfig, failed: Boolean,
    canWrite: Boolean, enabled: Boolean, onClick: () -> Unit
) {
    Column(
        Modifier.fillMaxWidth()
            .then(if (canWrite && enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { CalendarName(calendar) }
            when {
                failed -> Text("Inaccessible", color = MaterialTheme.colorScheme.error)
                event == null -> Text("—")
                else -> {
                    val type = config.typeById(event.typeId)
                    TypePill(type?.label ?: "Type inconnu", if (type != null) parseColor(type.color) else Color.Gray)
                }
            }
        }
        if (event != null) {
            if (event.note.isNotBlank()) Text(event.note, style = MaterialTheme.typography.bodyMedium)
            val author = when {
                event.updatedBy == null -> null
                else -> config.userById(event.updatedBy)?.displayName ?: "Ancien membre"
            }
            val on = event.updatedAt.atZone(ZoneId.systemDefault()).toLocalDate().format(UPDATED_FORMAT)
            if (author != null) Text("Modifié par $author le $on", style = MaterialTheme.typography.bodySmall, fontStyle = FontStyle.Italic)
            if (event.hasDuplicates) Text("Doublon : sera nettoyé au prochain enregistrement", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        if (canWrite && enabled) Text(if (event == null) "Toucher pour saisir" else "Toucher pour modifier", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun EditRow(calendar: AppCalendar, edit: DayEdit, config: AppConfig, saving: Boolean, viewModel: DaySheetViewModel) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        CalendarName(calendar)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            config.eventTypes.filter { it.active }.forEach { type ->
                FilterChip(
                    selected = edit.typeId == type.typeId,
                    onClick = { viewModel.selectType(type.typeId) },
                    label = { Text(type.label) },
                    leadingIcon = { ColorDot(type.color, size = 12) },
                    enabled = !saving
                )
            }
        }
        OutlinedTextField(
            value = edit.note, onValueChange = viewModel::setNote, enabled = !saving,
            label = { Text("Note (facultative)") },
            supportingText = { Text("${edit.note.length} / ${EventMapper.NOTE_MAX_LENGTH}") },
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = viewModel::save, enabled = !saving && edit.typeId != null && edit.isDirty) { Text("Enregistrer") }
            if (edit.original != null) OutlinedButton(onClick = viewModel::clearDay, enabled = !saving) { Text("Effacer le jour") }
            TextButton(onClick = viewModel::cancelEdit, enabled = !saving) { Text("Annuler") }
            if (saving) CircularProgressIndicator(Modifier.size(24.dp))
        }
    }
}
