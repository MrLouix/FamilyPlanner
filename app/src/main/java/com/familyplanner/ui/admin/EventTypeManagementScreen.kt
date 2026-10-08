package com.familyplanner.ui.admin

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.familyplanner.data.model.AppConfig
import com.familyplanner.data.model.EventType
import com.familyplanner.ui.common.ColorDot
import com.familyplanner.ui.common.PALETTE
import com.familyplanner.ui.common.TypeBadge
import com.familyplanner.ui.common.TypeDialog

/**
 * Types de journée (§9.5) : les types génériques, puis ceux propres à chaque calendrier. Dans
 * chaque groupe, les types actifs, puis les archivés (repliés).
 */
@Composable
fun EventTypeManagementScreen(onBack: () -> Unit, viewModel: EventTypeViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsState()
    val config = viewModel.config.collectAsState().value ?: return
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<EventType?>(null) }
    var deleting by remember { mutableStateOf<EventType?>(null) }
    var showArchived by remember { mutableStateOf(false) }
    val busy = state.busyMessage != null || state.retitle != null

    AdminScaffold(
        "Types de journée", onBack, state.busyMessage, state.error, state.info,
        floating = {
            ExtendedFloatingActionButton(onClick = { creating = true }, icon = { Icon(Icons.Default.Add, null) }, text = { Text("Nouveau") })
        }
    ) {
        state.retitle?.let { progress ->
            Text("Renommage dans Google Agenda : ${progress.processed} / ${progress.total}")
            LinearProgressIndicator(
                progress = { if (progress.total == 0) 1f else progress.processed.toFloat() / progress.total },
                modifier = Modifier.fillMaxWidth()
            )
        }
        val groups = listOf<Pair<String, String?>>("Tous les calendriers" to null) +
            config.sortedCalendars.map { "Propres à « ${it.name} »" to it.googleCalendarId }
        groups.forEach { (title, calendarId) ->
            val types = config.eventTypes.filter { it.calendarId == calendarId && it.active }
            if (calendarId != null && types.isEmpty()) return@forEach
            Row(verticalAlignment = Alignment.CenterVertically) {
                config.calendarById(calendarId)?.let { ColorDot(it.color, size = 12); Spacer(Modifier.width(6.dp)) }
                Text(title, style = MaterialTheme.typography.titleSmall)
            }
            types.forEach { type ->
                TypeCard(
                    type, config, retryPending = type.typeId in state.pendingRetitles, enabled = !busy,
                    canArchive = canArchive(config, type),
                    onEdit = { editing = type }, onArchive = { viewModel.setActive(type, false) },
                    onDelete = { deleting = type }, onRetry = { viewModel.retryRetitle(type.typeId) }
                )
            }
        }
        val archived = config.eventTypes.filter { !it.active }
        if (archived.isNotEmpty()) {
            TextButton(onClick = { showArchived = !showArchived }) {
                Text((if (showArchived) "Masquer" else "Afficher") + " les types archivés (${archived.size})")
            }
            if (showArchived) archived.forEach { type ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        TypeBadge(type.displayCode, config.colorOf(type))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(type.label)
                            Text(scopeLabel(config, type), style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { viewModel.setActive(type, true) }, enabled = !busy) { Text("Réactiver") }
                        TextButton(onClick = { deleting = type }, enabled = !busy) { Text("Supprimer") }
                    }
                }
            }
        }
    }

    if (creating) {
        TypeDialog(
            calendars = config.sortedCalendars, initial = null,
            defaultColor = PALETTE[(config.eventTypes.size + 3) % PALETTE.size],
            onConfirm = { label, code, calendarId, color, shade ->
                creating = false
                viewModel.create(label, code, calendarId, color, shade)
            },
            onDismiss = { creating = false }
        )
    }
    editing?.let { type ->
        TypeDialog(
            calendars = config.sortedCalendars, initial = type, defaultColor = type.color,
            onConfirm = { label, code, _, color, shade -> editing = null; viewModel.update(type, label, code, color, shade) },
            onDismiss = { editing = null }
        )
    }
    deleting?.let { type ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Supprimer « ${type.label} » définitivement ?") },
            text = { Text("Possible seulement si aucun jour n'utilise ce type. Sinon, archivez-le.") },
            confirmButton = { TextButton(onClick = { deleting = null; viewModel.delete(type) }) { Text("Supprimer") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Annuler") } }
        )
    }
}

private fun scopeLabel(config: AppConfig, type: EventType): String =
    config.calendarById(type.calendarId)?.let { "Propre à « ${it.name} »" } ?: "Tous les calendriers"

/** Chaque calendrier doit garder au moins un type actif proposé à la saisie. */
private fun canArchive(config: AppConfig, type: EventType): Boolean =
    config.calendars.all { cal -> config.activeTypesFor(cal.googleCalendarId).any { it.typeId != type.typeId } }

@Composable
private fun TypeCard(
    type: EventType, config: AppConfig, retryPending: Boolean, enabled: Boolean, canArchive: Boolean,
    onEdit: () -> Unit, onArchive: () -> Unit, onDelete: () -> Unit, onRetry: () -> Unit
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TypeBadge(type.displayCode, config.colorOf(type))
                Spacer(Modifier.width(12.dp))
                Text(type.label, style = MaterialTheme.typography.titleMedium)
            }
            if (type.code.isBlank()) {
                Text("Pas de code : modifiez le type pour en choisir un.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            Row {
                TextButton(onClick = onEdit, enabled = enabled) { Text("Modifier") }
                // Archiver est l'action par défaut à la place de « Supprimer » (D6).
                TextButton(onClick = onArchive, enabled = enabled && canArchive) { Text("Archiver") }
                TextButton(onClick = onDelete, enabled = enabled) { Text("Supprimer") }
                if (retryPending) TextButton(onClick = onRetry, enabled = enabled) { Text("Réessayer") }
            }
        }
    }
}
