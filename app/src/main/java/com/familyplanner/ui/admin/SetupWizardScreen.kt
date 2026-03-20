package com.familyplanner.ui.admin

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.familyplanner.data.model.AclRole
import com.familyplanner.data.model.AppUser
import com.familyplanner.data.model.EventCategory

/**
 * SetupWizardScreen — Assistant de première configuration FamilyPlanner en 6 étapes.
 *
 * Navigue automatiquement entre les étapes via l'état [SetupWizardUiState.currentStep].
 *
 * @param adminUser          Administrateur connecté (depuis AuthViewModel).
 * @param onSetupComplete    Callback déclenché quand l'étape SUMMARY est terminée
 *                           (navigation vers MonthlyCalendarScreen).
 * @param viewModel          SetupWizardViewModel injecté par Hilt.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupWizardScreen(
    adminUser: AppUser,
    onSetupComplete: () -> Unit = {},
    viewModel: SetupWizardViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    // Initialisation du ViewModel avec le profil admin
    LaunchedEffect(adminUser) {
        viewModel.initialize(adminUser)
    }

    // Afficher les erreurs via Snackbar
    LaunchedEffect(uiState.errorMessage) {
        uiState.errorMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearError()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Configuration FamilyPlanner",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold
                        )
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor    = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary
                )
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // Indicateur de progression (barre en haut)
            WizardProgressBar(currentStep = uiState.currentStep)

            // Contenu de l'étape courante
            AnimatedContent(
                targetState = uiState.currentStep,
                transitionSpec = {
                    slideInHorizontally { it } togetherWith slideOutHorizontally { -it }
                },
                label = "wizard_step_transition",
                modifier = Modifier.weight(1f)
            ) { step ->
                when (step) {
                    WizardStep.WELCOME -> StepWelcome(
                        onStart = { viewModel.startSetup() }
                    )

                    WizardStep.CREATING_INFRA -> StepCreatingInfra(
                        isLoading       = uiState.isLoading,
                        progressMessage = uiState.progressMessage,
                        infraCreated    = uiState.infraCreated,
                        errorMessage    = uiState.errorMessage,
                        onRetry         = { viewModel.retryInfrastructure() }
                    )

                    WizardStep.CALENDARS -> StepCalendars(
                        calendars  = uiState.calendars,
                        isLoading  = uiState.isLoading,
                        onAdd      = { name, color -> viewModel.addCalendar(name, color) },
                        onRemove   = { idx -> viewModel.removeCalendar(idx) },
                        onConfirm  = { viewModel.confirmCalendars() },
                        onSkip     = { viewModel.skipCalendars() }
                    )

                    WizardStep.EVENT_TYPES -> StepEventTypes(
                        eventTypes = uiState.eventTypes,
                        isLoading  = uiState.isLoading,
                        onAdd      = { label, color, cat -> viewModel.addEventType(label, color, cat) },
                        onRemove   = { idx -> viewModel.removeEventType(idx) },
                        onConfirm  = { viewModel.confirmEventTypes() },
                        onSkip     = { viewModel.skipEventTypes() }
                    )

                    WizardStep.INVITE_USERS -> StepInviteUsers(
                        users     = uiState.invitedUsers,
                        isLoading = uiState.isLoading,
                        onAdd     = { name, email, role -> viewModel.addUser(name, email, role) },
                        onRemove  = { idx -> viewModel.removeUser(idx) },
                        onConfirm = { viewModel.confirmInvitations() },
                        onSkip    = { viewModel.skipInvitations() }
                    )

                    WizardStep.SUMMARY -> StepSummary(
                        createdCalendarsCount = uiState.createdCalendarsCount,
                        createdTypesCount     = uiState.createdTypesCount,
                        invitedUsersCount     = uiState.invitedUsersCount,
                        onFinish              = {
                            viewModel.finishSetup()
                            onSetupComplete()
                        }
                    )
                }
            }
        }
    }
}

// =============================================================================
// Barre de progression
// =============================================================================

@Composable
private fun WizardProgressBar(currentStep: WizardStep) {
    val totalSteps  = WizardStep.values().size
    val currentIdx  = WizardStep.values().indexOf(currentStep)
    val progress    = (currentIdx + 1).toFloat() / totalSteps

    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text  = "Étape ${currentIdx + 1} / $totalSteps",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text  = stepLabel(currentStep),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

private fun stepLabel(step: WizardStep): String = when (step) {
    WizardStep.WELCOME        -> "Bienvenue"
    WizardStep.CREATING_INFRA -> "Infrastructure"
    WizardStep.CALENDARS      -> "Calendriers"
    WizardStep.EVENT_TYPES    -> "Types de journée"
    WizardStep.INVITE_USERS   -> "Invitations"
    WizardStep.SUMMARY        -> "Récapitulatif"
}

// =============================================================================
// Étape 1 — Bienvenue
// =============================================================================

@Composable
private fun StepWelcome(onStart: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = "👋", style = MaterialTheme.typography.displayMedium)

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text  = "Bienvenue dans FamilyPlanner",
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(16.dp))

        Surface(
            color  = MaterialTheme.colorScheme.surfaceVariant,
            shape  = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text  = "FamilyPlanner va créer des agendas Google Calendar pour stocker vos données.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text  = "Ces agendas seront visibles dans votre Google Calendar habituel :",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(modifier = Modifier.height(8.dp))
                BulletItem("📁 FamilyPlanner_Config — stocke la configuration de l'application")
                BulletItem("🗓 FamilyPlanner_Holidays — stocke les jours fériés collectifs")
                BulletItem("👤 Un agenda par membre de votre groupe")
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text  = "Aucun serveur tiers. Vos données restent dans Google Calendar.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(32.dp))

        Button(
            onClick   = onStart,
            modifier  = Modifier.fillMaxWidth().height(52.dp)
        ) {
            Text("Commencer la configuration")
        }
    }
}

// =============================================================================
// Étape 2 — Création de l'infrastructure
// =============================================================================

@Composable
private fun StepCreatingInfra(
    isLoading: Boolean,
    progressMessage: String,
    infraCreated: Boolean,
    errorMessage: String?,
    onRetry: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        when {
            errorMessage != null -> {
                Text(text = "❌", style = MaterialTheme.typography.displayMedium)
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text  = "Erreur",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.error
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text  = errorMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(24.dp))
                Button(onClick = onRetry, modifier = Modifier.fillMaxWidth()) {
                    Text("Réessayer")
                }
            }

            infraCreated -> {
                Text(text = "✅", style = MaterialTheme.typography.displayMedium)
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text  = "Agendas créés avec succès",
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text  = progressMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
            }

            isLoading -> {
                CircularProgressIndicator(modifier = Modifier.size(56.dp))
                Spacer(modifier = Modifier.height(24.dp))
                Text(
                    text  = progressMessage,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text  = "Ne quittez pas l'application…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

// =============================================================================
// Étape 3 — Calendriers applicatifs
// =============================================================================

@Composable
private fun StepCalendars(
    calendars: List<WizardCalendar>,
    isLoading: Boolean,
    onAdd: (String, String) -> Unit,
    onRemove: (Int) -> Unit,
    onConfirm: () -> Unit,
    onSkip: () -> Unit
) {
    var nameField  by remember { mutableStateOf("") }
    var colorField by remember { mutableStateOf("#4285F4") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text  = "Calendriers applicatifs",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            modifier = Modifier.padding(bottom = 4.dp)
        )
        Text(
            text  = "Créez un calendrier par membre de votre groupe (ex. \"Calendrier Papa\").",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Formulaire d'ajout
        OutlinedTextField(
            value        = nameField,
            onValueChange = { nameField = it },
            label        = { Text("Nom du calendrier") },
            placeholder  = { Text("ex. Calendrier Papa") },
            modifier     = Modifier.fillMaxWidth(),
            singleLine   = true
        )

        Spacer(modifier = Modifier.height(8.dp))

        ColorPickerRow(
            selectedColor = colorField,
            onColorSelected = { colorField = it }
        )

        Spacer(modifier = Modifier.height(8.dp))

        OutlinedButton(
            onClick  = {
                onAdd(nameField, colorField)
                nameField = ""
            },
            modifier = Modifier.fillMaxWidth(),
            enabled  = nameField.isNotBlank() && !isLoading
        ) {
            Icon(Icons.Default.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Ajouter ce calendrier")
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

        // Liste des calendriers ajoutés
        if (calendars.isEmpty()) {
            Text(
                text  = "Aucun calendrier ajouté.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(8.dp)
            )
        } else {
            LazyColumn(modifier = Modifier.weight(1f)) {
                itemsIndexed(calendars) { idx, cal ->
                    ListItem(
                        headlineContent = { Text(cal.name) },
                        leadingContent  = { ColorDot(cal.color) },
                        trailingContent = {
                            IconButton(onClick = { onRemove(idx) }) {
                                Icon(Icons.Default.Delete, "Supprimer", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    )
                    HorizontalDivider()
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Boutons bas de page
        if (isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = onSkip, modifier = Modifier.weight(1f), enabled = !isLoading) {
                Text("Ignorer")
            }
            Button(
                onClick  = onConfirm,
                modifier = Modifier.weight(1f),
                enabled  = calendars.isNotEmpty() && !isLoading
            ) {
                Text("Continuer")
            }
        }
    }
}

// =============================================================================
// Étape 4 — Types de journée
// =============================================================================

@Composable
private fun StepEventTypes(
    eventTypes: List<WizardEventType>,
    isLoading: Boolean,
    onAdd: (String, String, EventCategory) -> Unit,
    onRemove: (Int) -> Unit,
    onConfirm: () -> Unit,
    onSkip: () -> Unit
) {
    var labelField    by remember { mutableStateOf("") }
    var colorField    by remember { mutableStateOf("#34A853") }
    var categoryField by remember { mutableStateOf(EventCategory.WORK) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text  = "Types de journée",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            modifier = Modifier.padding(bottom = 4.dp)
        )
        Text(
            text  = "Définissez les types d'événements (ex. \"Matin travail\", \"Congé\").",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value         = labelField,
            onValueChange = { labelField = it },
            label         = { Text("Nom du type") },
            placeholder   = { Text("ex. Matin travail") },
            modifier      = Modifier.fillMaxWidth(),
            singleLine    = true
        )

        Spacer(modifier = Modifier.height(8.dp))

        ColorPickerRow(
            selectedColor   = colorField,
            onColorSelected = { colorField = it }
        )

        Spacer(modifier = Modifier.height(8.dp))

        CategoryDropdown(
            selected   = categoryField,
            onSelected = { categoryField = it }
        )

        Spacer(modifier = Modifier.height(8.dp))

        OutlinedButton(
            onClick  = {
                onAdd(labelField, colorField, categoryField)
                labelField = ""
            },
            modifier = Modifier.fillMaxWidth(),
            enabled  = labelField.isNotBlank() && !isLoading
        ) {
            Icon(Icons.Default.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Ajouter ce type")
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

        if (eventTypes.isEmpty()) {
            Text(
                text  = "Aucun type ajouté.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(8.dp)
            )
        } else {
            LazyColumn(modifier = Modifier.weight(1f)) {
                itemsIndexed(eventTypes) { idx, et ->
                    ListItem(
                        headlineContent    = { Text(et.label) },
                        supportingContent  = { Text(categoryLabel(et.category)) },
                        leadingContent     = { ColorDot(et.color) },
                        trailingContent    = {
                            IconButton(onClick = { onRemove(idx) }) {
                                Icon(Icons.Default.Delete, "Supprimer", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    )
                    HorizontalDivider()
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (isLoading) { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }

        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = onSkip, modifier = Modifier.weight(1f), enabled = !isLoading) {
                Text("Ignorer")
            }
            Button(
                onClick  = onConfirm,
                modifier = Modifier.weight(1f),
                enabled  = eventTypes.isNotEmpty() && !isLoading
            ) {
                Text("Continuer")
            }
        }
    }
}

// =============================================================================
// Étape 5 — Invitation des utilisateurs
// =============================================================================

@Composable
private fun StepInviteUsers(
    users: List<WizardUser>,
    isLoading: Boolean,
    onAdd: (String, String, AclRole) -> Unit,
    onRemove: (Int) -> Unit,
    onConfirm: () -> Unit,
    onSkip: () -> Unit
) {
    var nameField  by remember { mutableStateOf("") }
    var emailField by remember { mutableStateOf("") }
    var roleField  by remember { mutableStateOf(AclRole.WRITER) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text  = "Inviter des membres",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            modifier = Modifier.padding(bottom = 4.dp)
        )
        Text(
            text  = "Ajoutez les membres de votre groupe avec leur email Google.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(12.dp))

        OutlinedTextField(
            value         = nameField,
            onValueChange = { nameField = it },
            label         = { Text("Prénom / Nom affiché") },
            placeholder   = { Text("ex. Maman") },
            modifier      = Modifier.fillMaxWidth(),
            singleLine    = true
        )

        Spacer(modifier = Modifier.height(8.dp))

        OutlinedTextField(
            value         = emailField,
            onValueChange = { emailField = it },
            label         = { Text("Email Google") },
            placeholder   = { Text("ex. maman@gmail.com") },
            modifier      = Modifier.fillMaxWidth(),
            singleLine    = true
        )

        Spacer(modifier = Modifier.height(8.dp))

        RoleDropdown(selected = roleField, onSelected = { roleField = it })

        Spacer(modifier = Modifier.height(8.dp))

        OutlinedButton(
            onClick  = {
                onAdd(nameField, emailField, roleField)
                nameField  = ""
                emailField = ""
            },
            modifier = Modifier.fillMaxWidth(),
            enabled  = nameField.isNotBlank() && emailField.isNotBlank() && !isLoading
        ) {
            Icon(Icons.Default.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Ajouter ce membre")
        }

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

        if (users.isEmpty()) {
            Text(
                text  = "Aucun membre ajouté.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(8.dp)
            )
        } else {
            LazyColumn(modifier = Modifier.weight(1f)) {
                itemsIndexed(users) { idx, user ->
                    ListItem(
                        headlineContent   = { Text(user.displayName) },
                        supportingContent = { Text("${user.googleEmail} · ${roleLabel(user.role)}") },
                        trailingContent   = {
                            IconButton(onClick = { onRemove(idx) }) {
                                Icon(Icons.Default.Delete, "Supprimer", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    )
                    HorizontalDivider()
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        if (isLoading) { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }

        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = onSkip, modifier = Modifier.weight(1f), enabled = !isLoading) {
                Text("Ignorer")
            }
            Button(
                onClick  = onConfirm,
                modifier = Modifier.weight(1f),
                enabled  = users.isNotEmpty() && !isLoading
            ) {
                Text("Terminer")
            }
        }
    }
}

// =============================================================================
// Étape 6 — Récapitulatif
// =============================================================================

@Composable
private fun StepSummary(
    createdCalendarsCount: Int,
    createdTypesCount: Int,
    invitedUsersCount: Int,
    onFinish: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = "🎉", style = MaterialTheme.typography.displayMedium)

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text  = "Configuration terminée !",
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(16.dp))

        Surface(
            color    = MaterialTheme.colorScheme.surfaceVariant,
            shape    = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text  = "Ce qui a été créé :",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                )
                SummaryRow(emoji = "📁", text = "2 agendas techniques Google (Config + Holidays)")
                SummaryRow(emoji = "🗓", text = "$createdCalendarsCount agenda(s) applicatif(s)")
                SummaryRow(emoji = "🏷", text = "$createdTypesCount type(s) de journée")
                SummaryRow(emoji = "👤", text = "$invitedUsersCount utilisateur(s) invité(s)")
            }
        }

        Spacer(modifier = Modifier.height(32.dp))

        Button(
            onClick   = onFinish,
            modifier  = Modifier.fillMaxWidth().height(52.dp)
        ) {
            Text("Accéder à l'application")
        }
    }
}

// =============================================================================
// Composants réutilisables
// =============================================================================

@Composable
private fun BulletItem(text: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text("• ", style = MaterialTheme.typography.bodySmall)
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun SummaryRow(emoji: String, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(emoji, style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

/** Pastille colorée (cercle de 20dp). */
@Composable
private fun ColorDot(hexColor: String) {
    val color = try {
        Color(android.graphics.Color.parseColor(hexColor))
    } catch (e: Exception) {
        MaterialTheme.colorScheme.primary
    }
    Box(
        modifier = Modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(color)
    )
}

/** Sélecteur de couleur rapide (palette fixe). */
@Composable
private fun ColorPickerRow(
    selectedColor: String,
    onColorSelected: (String) -> Unit
) {
    val palette = listOf(
        "#4285F4", "#34A853", "#EA4335", "#FBBC05",
        "#9C27B0", "#FF5722", "#607D8B", "#009688"
    )

    Column {
        Text(
            text  = "Couleur",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            palette.forEach { hex ->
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

/** Dropdown de sélection de catégorie. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryDropdown(
    selected: EventCategory,
    onSelected: (EventCategory) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded  = expanded,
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
            expanded  = expanded,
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

/** Dropdown de sélection de rôle ACL. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RoleDropdown(
    selected: AclRole,
    onSelected: (AclRole) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded  = expanded,
        onExpandedChange = { expanded = it }
    ) {
        OutlinedTextField(
            value         = roleLabel(selected),
            onValueChange = {},
            readOnly      = true,
            label         = { Text("Rôle") },
            trailingIcon  = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier      = Modifier.fillMaxWidth().menuAnchor()
        )
        ExposedDropdownMenu(
            expanded  = expanded,
            onDismissRequest = { expanded = false }
        ) {
            listOf(AclRole.READER, AclRole.WRITER).forEach { role ->
                DropdownMenuItem(
                    text    = { Text(roleLabel(role)) },
                    onClick = {
                        onSelected(role)
                        expanded = false
                    }
                )
            }
        }
    }
}

// =============================================================================
// Helpers de labels
// =============================================================================

private fun categoryLabel(category: EventCategory): String = when (category) {
    EventCategory.WORK    -> "Travail"
    EventCategory.LEAVE   -> "Congé"
    EventCategory.HOLIDAY -> "Jour férié"
    EventCategory.CUSTOM  -> "Personnalisé"
}

private fun roleLabel(role: AclRole): String = when (role) {
    AclRole.READER -> "Lecteur (lecture seule)"
    AclRole.WRITER -> "Contributeur (lecture + écriture)"
    AclRole.ADMIN  -> "Administrateur"
}
