package com.familyplanner.ui.admin

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.familyplanner.data.model.CalendarRole
import com.familyplanner.data.repository.MemberAccess
import com.familyplanner.ui.common.MemberDialog
import com.familyplanner.ui.common.shareInvitation

/** Membres et accès (§9.5). */
@Composable
fun UserManagementScreen(viewModel: AdminViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsState()
    val config = viewModel.config.collectAsState().value ?: return
    val context = LocalContext.current
    var editing by remember { mutableStateOf<MemberAccess?>(null) }
    var inviting by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<MemberAccess?>(null) }

    LaunchedEffect(Unit) { viewModel.loadMembers() }

    AdminScaffold(
        "Membres", onBack, state.busyMessage, state.error, state.info, onRefresh = viewModel::refresh,
        floating = {
            ExtendedFloatingActionButton(onClick = { inviting = true }, icon = { Icon(Icons.Default.Add, null) }, text = { Text("Inviter") })
        }
    ) {
        OutlinedButton(onClick = { shareInvitation(context, config.meta.familyName, config.configCalendarId) }) { Text("Partager l'invitation") }
        if (state.adminCount == 1) Text("Conseil : nommez un second administrateur.", style = MaterialTheme.typography.bodySmall)
        val members = state.members ?: return@AdminScaffold
        members.sortedBy { it.user.displayName.lowercase() }.forEach { member ->
            Card(Modifier.fillMaxWidth().clickable(enabled = !state.busy) { editing = member }) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(member.user.displayName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        if (member.isAdmin) AssistChip(onClick = {}, label = { Text("Admin") })
                    }
                    Text(member.user.googleEmail, style = MaterialTheme.typography.bodySmall)
                    val summary = if (member.isAdmin) "Tous les calendriers" else config.sortedCalendars.mapNotNull { cal ->
                        if (cal.googleCalendarId in member.ownedCalendars) "${cal.name} (créateur)"
                        else member.roles[cal.googleCalendarId]?.let { role -> "${cal.name} (${roleLabel(role)})" }
                    }.joinToString().ifEmpty { "Aucun accès" }
                    Text(summary, style = MaterialTheme.typography.bodySmall)
                    val isLastAdmin = member.isAdmin && state.adminCount <= 1
                    if (member.user.googleEmail != viewModel.myEmail && !isLastAdmin && !member.isFamilyOwner) {
                        TextButton(onClick = { removing = member }, enabled = !state.busy) { Text("Retirer") }
                    }
                }
            }
        }
    }

    if (inviting || editing != null) {
        val initial = editing
        MemberDialog(
            calendars = config.sortedCalendars,
            initial = initial,
            existingEmails = config.users.map { it.googleEmail }.toSet(),
            lockAdmin = initial?.isAdmin == true && state.adminCount <= 1,
            onConfirm = { name, email, isAdmin, roles ->
                inviting = false; editing = null
                viewModel.saveMember(initial?.user, name, email, isAdmin, roles)
            },
            onDismiss = { inviting = false; editing = null }
        )
    }
    removing?.let { member ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Retirer ${member.user.displayName} ?") },
            text = { Text("Tous ses partages Google seront supprimés. Ses saisies restent et s'afficheront « Ancien membre ».") },
            confirmButton = { TextButton(onClick = { removing = null; viewModel.removeMember(member) }) { Text("Retirer") } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Annuler") } }
        )
    }
}

fun roleLabel(role: CalendarRole) = when (role) {
    CalendarRole.READER -> "lecteur"
    CalendarRole.WRITER -> "éditeur"
    CalendarRole.OWNER -> "admin"
}
