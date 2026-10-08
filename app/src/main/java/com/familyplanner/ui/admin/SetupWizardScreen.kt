package com.familyplanner.ui.admin

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.familyplanner.data.holidays.SchoolHolidaysSource
import com.familyplanner.ui.common.ColorDot
import com.familyplanner.ui.common.TypeBadge
import com.familyplanner.ui.common.TypeDialog
import androidx.compose.material3.FilterChip
import com.familyplanner.ui.common.MemberDialog
import com.familyplanner.ui.common.NameColorDialog
import com.familyplanner.ui.common.PALETTE
import com.familyplanner.ui.common.shareInvitation

/** Assistant de création en 6 étapes (§8.3). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupWizardScreen(viewModel: SetupWizardViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    var dialog by rememberSaveable { mutableStateOf<String?>(null) }

    BackHandler(enabled = state.step in 4..6 && !state.busy) { viewModel.goTo(state.step - 1) }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Nouvelle famille – étape ${state.step} / 6") }) }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (state.busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(state.busyMessage.orEmpty())
            }
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            state.info?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            val config = state.config

            when (state.step) {
                1 -> {
                    Text("Bienvenue", style = MaterialTheme.typography.headlineSmall)
                    Text("FamilyPlanner va créer des agendas dans votre compte Google. Ils seront visibles dans Google Agenda.")
                    OutlinedTextField(
                        value = state.familyName, onValueChange = viewModel::setFamilyName,
                        label = { Text("Nom de la famille") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                    Text("Zone de vacances scolaires", style = MaterialTheme.typography.titleSmall)
                    Text("Les vacances de votre zone seront affichées dans le calendrier.", style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (SchoolHolidaysSource.ZONES.map { it to "Zone $it" } + (null to "Aucune")).forEach { (zone, label) ->
                            FilterChip(selected = state.schoolZone == zone, onClick = { viewModel.setSchoolZone(zone) }, label = { Text(label) })
                        }
                    }
                    Button(onClick = viewModel::createInfrastructure, enabled = state.familyName.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                        Text("Commencer")
                    }
                    TextButton(onClick = viewModel::cancelCreation) { Text("Annuler") }
                }
                2 -> {
                    Text("Création des agendas", style = MaterialTheme.typography.headlineSmall)
                    Text("Agenda de configuration, agenda des congés collectifs et votre profil d'administrateur.")
                    if (!state.busy) {
                        if (config == null || state.error != null) {
                            Button(onClick = viewModel::createInfrastructure) { Text("Réessayer") }
                        } else {
                            Button(onClick = { viewModel.goTo(3) }, modifier = Modifier.fillMaxWidth()) { Text("Continuer") }
                        }
                    }
                }
                3 -> if (config != null) {
                    Text("Calendriers", style = MaterialTheme.typography.headlineSmall)
                    Text("Un calendrier par personne (« Papa ») ou par thème (« Garde enfants »). Au moins un.")
                    config.sortedCalendars.forEach { cal ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ColorDot(cal.color, size = 20)
                            Spacer(Modifier.width(12.dp))
                            Text(cal.name)
                        }
                    }
                    OutlinedButton(onClick = { dialog = "calendar" }, enabled = !state.busy) {
                        Text(if (config.calendars.isEmpty()) "Ajouter un calendrier" else "Ajouter un autre calendrier")
                    }
                    Button(onClick = { viewModel.goTo(4) }, enabled = config.calendars.isNotEmpty() && !state.busy, modifier = Modifier.fillMaxWidth()) {
                        Text("Continuer")
                    }
                }
                4 -> if (config != null) {
                    Text("Types de journée", style = MaterialTheme.typography.headlineSmall)
                    Text("Au moins un. Un type peut être commun à tous les calendriers, ou propre à un calendrier (il prend alors une nuance de sa couleur). Son code de 2 caractères s'affiche dans le calendrier.")
                    config.eventTypes.forEach { type ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TypeBadge(type.displayCode, config.colorOf(type))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(type.label)
                                Text(config.calendarById(type.calendarId)?.name ?: "Tous les calendriers", style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(onClick = { viewModel.deleteType(type) }, enabled = !state.busy) { Text("Retirer") }
                        }
                    }
                    val missing = SetupWizardViewModel.SUGGESTED_TYPES.filter { s -> config.eventTypes.none { it.label == s.label } }
                    if (missing.isNotEmpty()) {
                        Text("Suggestions :", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            missing.forEach { suggestion ->
                                AssistChip(onClick = { dialog = "type:${suggestion.label}" }, enabled = !state.busy,
                                    label = { Text(suggestion.label) }, leadingIcon = { TypeBadge(suggestion.code, suggestion.color) })
                            }
                        }
                    }
                    OutlinedButton(onClick = { dialog = "type" }, enabled = !state.busy) { Text("Ajouter un autre type") }
                    Button(onClick = { viewModel.goTo(5) }, enabled = config.eventTypes.isNotEmpty() && !state.busy, modifier = Modifier.fillMaxWidth()) {
                        Text("Continuer")
                    }
                }
                5 -> if (config != null) {
                    Text("Membres", style = MaterialTheme.typography.headlineSmall)
                    Text("Invitez les membres de la famille et choisissez leurs accès. Conseil : nommez un second administrateur.")
                    config.users.filter { it.googleEmail != viewModel.myEmail }.forEach { user ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text(user.displayName, style = MaterialTheme.typography.titleSmall)
                                Text(user.googleEmail, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    OutlinedButton(onClick = { dialog = "member" }, enabled = !state.busy) { Text("Ajouter un membre") }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { viewModel.goTo(6) }, enabled = !state.busy) { Text("Passer") }
                        Button(onClick = { viewModel.goTo(6) }, enabled = !state.busy) { Text("Continuer") }
                    }
                }
                6 -> if (config != null) {
                    Text("Récapitulatif", style = MaterialTheme.typography.headlineSmall)
                    Text("${config.calendars.size} calendrier(s) créé(s), ${config.eventTypes.size} type(s), ${config.users.size - 1} membre(s) invité(s).")
                    Text("Chaque membre reçoit un e-mail de Google. Envoyez-lui aussi le code d'invitation, en secours.")
                    OutlinedButton(onClick = { shareInvitation(context, config.meta.familyName, config.configCalendarId) }) {
                        Text("Partager l'invitation")
                    }
                    Button(onClick = viewModel::finish, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
                        Text("Accéder à l'application")
                    }
                }
            }
        }
    }

    val config = state.config
    when (dialog) {
        "calendar" -> NameColorDialog(
            title = "Nouveau calendrier", nameLabel = "Nom",
            initialColor = PALETTE[(config?.calendars?.size ?: 0) % PALETTE.size],
            onConfirm = { name, color -> dialog = null; viewModel.addCalendar(name, color) },
            onDismiss = { dialog = null }
        )
        "member" -> if (config != null) MemberDialog(
            calendars = config.sortedCalendars,
            initial = null,
            existingEmails = config.users.map { it.googleEmail }.toSet(),
            lockAdmin = false,
            onConfirm = { name, email, isAdmin, roles -> dialog = null; viewModel.inviteMember(name, email, isAdmin, roles) },
            onDismiss = { dialog = null }
        )
        else -> if (dialog?.startsWith("type") == true && config != null) {
            // Suggestion pré-remplie, modifiable (libellé, code, portée, couleur)
            val suggestion = SetupWizardViewModel.SUGGESTED_TYPES.firstOrNull { "type:${it.label}" == dialog }
            TypeDialog(
                calendars = config.sortedCalendars,
                initial = null,
                defaultColor = suggestion?.color ?: PALETTE[(config.eventTypes.size + 3) % PALETTE.size],
                initialLabel = suggestion?.label.orEmpty(),
                initialCode = suggestion?.code.orEmpty(),
                onConfirm = { label, code, calendarId, color, shade -> dialog = null; viewModel.addType(label, code, calendarId, color, shade) },
                onDismiss = { dialog = null }
            )
        }
    }
}
