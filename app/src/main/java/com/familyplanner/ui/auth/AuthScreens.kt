package com.familyplanner.ui.auth

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.familyplanner.data.model.FamilyCandidate
import com.familyplanner.ui.common.LoadingBox

@Composable
private fun ScreenColumn(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) { content() }
}

/** Écran de connexion (§7.2). */
@Composable
fun AuthScreen(errorMessage: String?, onSignIn: () -> Unit, onRetry: (() -> Unit)?) {
    ScreenColumn {
        Spacer(Modifier.height(48.dp))
        Text("Family Planner", style = MaterialTheme.typography.headlineLarge)
        Text(
            "Les plannings de la famille, rangés dans Google Agenda.",
            textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge
        )
        Spacer(Modifier.height(32.dp))
        if (errorMessage != null) {
            Text(errorMessage, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
            if (onRetry != null) OutlinedButton(onClick = onRetry) { Text("Réessayer") }
        }
        Button(onClick = onSignIn, modifier = Modifier.fillMaxWidth()) { Text("Se connecter avec Google") }
    }
}

/** Écran Créer / Rejoindre (§8.2). L'application ne crée jamais de famille sans demande explicite. */
@Composable
fun JoinOrCreateScreen(
    email: String,
    state: JoinUiState,
    onSearch: () -> Unit,
    onJoinWithCode: (String) -> Unit,
    onRequestCreate: () -> Unit,
    onConfirmCreate: () -> Unit,
    onJoinExisting: (FamilyCandidate) -> Unit,
    onDismissWarning: () -> Unit,
    onSignOut: () -> Unit
) {
    var code by rememberSaveable { mutableStateOf("") }
    if (state.busy) {
        LoadingBox("Recherche en cours…")
        return
    }
    ScreenColumn {
        Text("Bienvenue", style = MaterialTheme.typography.headlineMedium)
        Text("Connecté avec $email", style = MaterialTheme.typography.bodyMedium)
        state.message?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Rejoindre une famille", style = MaterialTheme.typography.titleMedium)
                Text("Un administrateur vous a invité ? Lancez la recherche ; si elle échoue, collez le code d'invitation qu'il vous a envoyé.")
                Button(onClick = onSearch, modifier = Modifier.fillMaxWidth()) { Text("Rechercher mon invitation") }
                OutlinedTextField(
                    value = code, onValueChange = { code = it }, label = { Text("Code d'invitation") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(onClick = { onJoinWithCode(code) }, enabled = code.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                    Text("Rejoindre avec ce code")
                }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Créer une famille", style = MaterialTheme.typography.titleMedium)
                Text("Vous deviendrez administrateur. Les agendas seront créés dans votre compte Google.")
                OutlinedButton(onClick = onRequestCreate, modifier = Modifier.fillMaxWidth()) { Text("Créer une famille") }
            }
        }
        TextButton(onClick = onSignOut) { Text("Changer de compte") }
    }

    val existing = state.existingFamily
    if (state.confirmCreate && existing != null) {
        AlertDialog(
            onDismissRequest = onDismissWarning,
            title = { Text("Famille déjà accessible") },
            text = { Text(
                "Vous avez déjà accès à la famille « ${existing.familyName} »" +
                    (existing.ownerEmail?.let { ", créée par $it" } ?: "") +
                    ". Voulez-vous plutôt la rejoindre ?"
            ) },
            confirmButton = { TextButton(onClick = { onJoinExisting(existing) }) { Text("La rejoindre") } },
            dismissButton = { TextButton(onClick = onConfirmCreate) { Text("Créer quand même") } }
        )
    }
}

/**
 * Famille(s) trouvée(s) : une seule est active par installation (§8.1). Le créateur est affiché
 * pour que l'utilisateur ne rejoigne qu'une famille dont il connaît l'administrateur.
 */
@Composable
fun ChooseFamilyScreen(
    candidates: List<FamilyCandidate>,
    myEmail: String?,
    onChoose: (FamilyCandidate) -> Unit,
    onDecline: () -> Unit,
    onSignOut: () -> Unit
) {
    ScreenColumn {
        Text(
            if (candidates.size == 1) "Rejoindre cette famille ?" else "Choisissez votre famille",
            style = MaterialTheme.typography.headlineSmall
        )
        Text(
            "Ne rejoignez une famille que si vous connaissez la personne qui l'a créée.",
            textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium
        )
        candidates.forEach { candidate ->
            Card(Modifier.fillMaxWidth().clickable { onChoose(candidate) }) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(candidate.familyName, style = MaterialTheme.typography.titleMedium)
                    Text(
                        when (val owner = candidate.ownerEmail) {
                            null -> "Créateur inconnu"
                            myEmail -> "Créée par vous"
                            else -> "Créée par $owner"
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
        HorizontalDivider()
        TextButton(onClick = onDecline) {
            Text(if (candidates.size == 1) "Ce n'est pas ma famille" else "Aucune de ces familles")
        }
        TextButton(onClick = onSignOut) { Text("Changer de compte") }
    }
}

/** Compte connecté sans `USER_DEF` (§8.1). */
@Composable
fun WaitingInvitationScreen(email: String, onCheckAgain: () -> Unit, onSignOut: () -> Unit) {
    ScreenColumn {
        Spacer(Modifier.height(48.dp))
        Text("En attente d'invitation", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Le compte $email n'est pas encore membre de cette famille. Demandez à un administrateur de vous inviter avec cette adresse.",
            textAlign = TextAlign.Center
        )
        Button(onClick = onCheckAgain) { Text("Vérifier à nouveau") }
        TextButton(onClick = onSignOut) { Text("Changer de compte") }
    }
}

/** Assistant inachevé, vu par un membre non admin (§8.1). */
@Composable
fun SetupInProgressScreen(onCheckAgain: () -> Unit, onSignOut: () -> Unit) {
    ScreenColumn {
        Spacer(Modifier.height(48.dp))
        Text("Configuration en cours par l'administrateur", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Button(onClick = onCheckAgain) { Text("Vérifier à nouveau") }
        TextButton(onClick = onSignOut) { Text("Changer de compte") }
    }
}
