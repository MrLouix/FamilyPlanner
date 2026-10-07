package com.familyplanner.ui.admin

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.familyplanner.data.model.AppCalendar
import com.familyplanner.ui.common.ColorDot
import com.familyplanner.ui.common.NameColorDialog
import com.familyplanner.ui.common.PALETTE

/** Calendriers (§9.5). Les agendas techniques (config, congés collectifs) n'y figurent pas. */
@Composable
fun CalendarManagementScreen(viewModel: AdminViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsState()
    val config = viewModel.config.collectAsState().value ?: return
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<AppCalendar?>(null) }
    var deleting by remember { mutableStateOf<AppCalendar?>(null) }

    LaunchedEffect(Unit) {
        viewModel.loadMembers()
        viewModel.loadMissingCalendars()
    }

    AdminScaffold(
        "Calendriers", onBack, state.busyMessage, state.error, state.info, onRefresh = viewModel::refresh,
        floating = {
            ExtendedFloatingActionButton(onClick = { creating = true }, icon = { Icon(Icons.Default.Add, null) }, text = { Text("Nouveau") })
        }
    ) {
        config.sortedCalendars.forEach { calendar ->
            val missing = calendar.googleCalendarId in state.missingCalendars
            Card(Modifier.fillMaxWidth().clickable(enabled = !state.busy && !missing) { editing = calendar }) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ColorDot(calendar.color, size = 20)
                        Spacer(Modifier.width(12.dp))
                        Text(calendar.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    }
                    if (missing) {
                        Text("Calendrier introuvable", color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { viewModel.deleteCalendar(calendar) }, enabled = !state.busy) { Text("Retirer") }
                    } else {
                        // Accès : lus dans les partages Google (acl.list)
                        val access = state.members.orEmpty().mapNotNull { m ->
                            when {
                                m.isAdmin -> null
                                else -> m.roles[calendar.googleCalendarId]?.let { "${m.user.displayName} (${roleLabel(it)})" }
                            }
                        }
                        Text(
                            if (access.isEmpty()) "Accès : administrateurs uniquement" else "Accès : " + access.joinToString(),
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row {
                            TextButton(onClick = { editing = calendar }, enabled = !state.busy) { Text("Modifier") }
                            TextButton(onClick = { deleting = calendar }, enabled = !state.busy) { Text("Supprimer") }
                        }
                    }
                }
            }
        }
        Text("Les accès des membres se règlent dans « Membres ».", style = MaterialTheme.typography.bodySmall)
    }

    if (creating) {
        NameColorDialog(
            title = "Nouveau calendrier", nameLabel = "Nom", initialColor = PALETTE[config.calendars.size % PALETTE.size],
            confirmLabel = "Créer",
            onConfirm = { name, color -> creating = false; viewModel.createCalendar(name, color) },
            onDismiss = { creating = false }
        )
    }
    editing?.let { calendar ->
        NameColorDialog(
            title = "Modifier le calendrier", nameLabel = "Nom", initialName = calendar.name, initialColor = calendar.color,
            onConfirm = { name, color -> editing = null; viewModel.updateCalendar(calendar, name, color) },
            onDismiss = { editing = null }
        )
    }
    deleting?.let { calendar ->
        var typed by remember(calendar) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Supprimer « ${calendar.name} » ?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("L'agenda Google et toutes ses saisies seront supprimés définitivement. Tapez le nom du calendrier pour confirmer.")
                    OutlinedTextField(typed, { typed = it }, singleLine = true, label = { Text(calendar.name) })
                }
            },
            confirmButton = {
                TextButton(onClick = { deleting = null; viewModel.deleteCalendar(calendar) }, enabled = typed.trim() == calendar.name) {
                    Text("Supprimer définitivement")
                }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Annuler") } }
        )
    }
}
