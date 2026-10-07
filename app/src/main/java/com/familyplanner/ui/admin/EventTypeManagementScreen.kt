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
import com.familyplanner.data.model.EventType
import com.familyplanner.ui.common.ColorDot
import com.familyplanner.ui.common.NameColorDialog
import com.familyplanner.ui.common.PALETTE

/** Types de journée (§9.5) : actifs, puis archivés (repliés). */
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
        val (active, archived) = config.eventTypes.partition { it.active }
        active.forEach { type ->
            TypeCard(type, retryPending = type.typeId in state.pendingRetitles, enabled = !busy,
                onEdit = { editing = type }, onArchive = { viewModel.setActive(type, false) },
                onDelete = { deleting = type }, onRetry = { viewModel.retryRetitle(type.typeId) },
                canArchive = active.size > 1)
        }
        if (archived.isNotEmpty()) {
            TextButton(onClick = { showArchived = !showArchived }) {
                Text((if (showArchived) "Masquer" else "Afficher") + " les types archivés (${archived.size})")
            }
            if (showArchived) archived.forEach { type ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        ColorDot(type.color, size = 20)
                        Spacer(Modifier.width(12.dp))
                        Text(type.label, Modifier.weight(1f))
                        TextButton(onClick = { viewModel.setActive(type, true) }, enabled = !busy) { Text("Réactiver") }
                        TextButton(onClick = { deleting = type }, enabled = !busy) { Text("Supprimer") }
                    }
                }
            }
        }
    }

    if (creating) {
        NameColorDialog(
            title = "Nouveau type de journée", nameLabel = "Libellé",
            initialColor = PALETTE[(config.eventTypes.size + 3) % PALETTE.size], confirmLabel = "Créer",
            onConfirm = { label, color -> creating = false; viewModel.create(label, color) },
            onDismiss = { creating = false }
        )
    }
    editing?.let { type ->
        NameColorDialog(
            title = "Modifier le type", nameLabel = "Libellé", initialName = type.label, initialColor = type.color,
            onConfirm = { label, color -> editing = null; viewModel.update(type, label, color) },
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

@Composable
private fun TypeCard(
    type: EventType, retryPending: Boolean, enabled: Boolean, canArchive: Boolean,
    onEdit: () -> Unit, onArchive: () -> Unit, onDelete: () -> Unit, onRetry: () -> Unit
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ColorDot(type.color, size = 20)
                Spacer(Modifier.width(12.dp))
                Text(type.label, style = MaterialTheme.typography.titleMedium)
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
