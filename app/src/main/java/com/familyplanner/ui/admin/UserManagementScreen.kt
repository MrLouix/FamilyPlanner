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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.familyplanner.data.model.AclRole
import com.familyplanner.data.model.AppUser
import kotlinx.coroutines.launch

/**
 * UserManagementScreen — Gestion des utilisateurs FamilyPlanner.
 *
 * Fonctionnalités :
 * - Liste tous les utilisateurs configurés dans FamilyPlanner_Config.
 * - Ajouter un utilisateur (nom, email, statut admin).
 * - Supprimer un utilisateur avec confirmation (protection du dernier admin).
 * - Modifier le rôle et le statut admin d'un utilisateur existant.
 *
 * Communique avec [AdminViewModel] qui orchestre [ConfigRepository] et [GoogleCalendarRepository].
 *
 * @param onNavigateBack  Callback de retour vers AdminScreen.
 * @param viewModel       AdminViewModel partagé.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserManagementScreen(
    onNavigateBack: () -> Unit = {},
    viewModel: AdminViewModel = hiltViewModel()
) {
    val uiState           by viewModel.uiState.collectAsState()
    val snackbarHostState  = remember { SnackbarHostState() }
    val sheetState         = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope              = rememberCoroutineScope()

    // Sheet d'ajout
    var showAddSheet       by remember { mutableStateOf(false) }
    // User sélectionné pour modification
    var editUser           by remember { mutableStateOf<AppUser?>(null) }
    // User sélectionné pour suppression
    var deleteUser         by remember { mutableStateOf<AppUser?>(null) }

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
                        text = "Gestion des utilisateurs",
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
                            contentDescription = "Ajouter un utilisateur",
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

            val users = uiState.config?.users ?: emptyList()
            val calendars = uiState.config?.calendars ?: emptyList()

            if (users.isEmpty() && !uiState.isLoading) {
                // Écran vide
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement   = Arrangement.Center,
                    horizontalAlignment   = Alignment.CenterHorizontally
                ) {
                    Icon(
                        Icons.Default.Person,
                        contentDescription = null,
                        modifier = Modifier.size(64.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "Aucun utilisateur configuré.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { showAddSheet = true }) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Ajouter un utilisateur")
                    }
                }
            } else {
                LazyColumn(modifier = Modifier.weight(1f)) {
                    items(users, key = { it.userId }) { user ->
                        UserListItem(
                            user     = user,
                            onEdit   = { editUser = user },
                            onDelete = { deleteUser = user }
                        )
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    // -----------------------------------------------------------------------
    // Bottom Sheet — Ajout d'un utilisateur
    // -----------------------------------------------------------------------
    if (showAddSheet) {
        ModalBottomSheet(
            sheetState       = sheetState,
            onDismissRequest = { showAddSheet = false }
        ) {
            AddUserForm(
                onAdd = { displayName, email, isAdmin, role ->
                    viewModel.addUser(displayName, email, isAdmin, role)
                    scope.launch { sheetState.hide() }.invokeOnCompletion { showAddSheet = false }
                },
                onDismiss = {
                    scope.launch { sheetState.hide() }.invokeOnCompletion { showAddSheet = false }
                }
            )
        }
    }

    // -----------------------------------------------------------------------
    // Bottom Sheet — Modification d'un utilisateur
    // -----------------------------------------------------------------------
    editUser?.let { user ->
        val calendars = uiState.config?.calendars ?: emptyList()
        val aclRules  = uiState.config?.aclRules  ?: emptyList()
        ModalBottomSheet(
            sheetState       = sheetState,
            onDismissRequest = { editUser = null }
        ) {
            EditUserForm(
                user      = user,
                calendars = calendars,
                aclRules  = aclRules,
                onUpdateRole = { calendarId, newRole ->
                    viewModel.updateUserRole(user.userId, calendarId, newRole)
                },
                onUpdateAdmin = { isAdmin ->
                    viewModel.updateUserAdminStatus(user.userId, isAdmin)
                },
                onDismiss = {
                    scope.launch { sheetState.hide() }.invokeOnCompletion { editUser = null }
                }
            )
        }
    }

    // -----------------------------------------------------------------------
    // Dialog — Confirmation de suppression
    // -----------------------------------------------------------------------
    deleteUser?.let { user ->
        AlertDialog(
            onDismissRequest = { deleteUser = null },
            icon  = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Supprimer l'utilisateur ?") },
            text  = {
                Text("\"${user.displayName}\" (${user.googleEmail}) sera retiré de FamilyPlanner et " +
                    "ses accès aux agendas seront révoqués.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteUser(user.userId)
                        deleteUser = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) { Text("Supprimer") }
            },
            dismissButton = {
                TextButton(onClick = { deleteUser = null }) { Text("Annuler") }
            }
        )
    }
}

// =============================================================================
// UserListItem
// =============================================================================

@Composable
private fun UserListItem(
    user: AppUser,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val initial = user.displayName.firstOrNull()?.uppercase() ?: "?"

    ListItem(
        headlineContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(user.displayName, style = MaterialTheme.typography.bodyLarge)
                if (user.isAdmin) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.Default.AdminPanelSettings,
                        contentDescription = "Administrateur",
                        tint     = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        },
        supportingContent = { Text(user.googleEmail, style = MaterialTheme.typography.bodySmall) },
        leadingContent = {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text  = initial,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )
            }
        },
        trailingContent = {
            Row {
                IconButton(onClick = onEdit) {
                    Icon(Icons.Default.Edit, "Modifier", tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, "Supprimer", tint = MaterialTheme.colorScheme.error)
                }
            }
        }
    )
}

// =============================================================================
// AddUserForm — Formulaire d'ajout
// =============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddUserForm(
    onAdd: (String, String, Boolean, AclRole) -> Unit,
    onDismiss: () -> Unit
) {
    var displayName by remember { mutableStateOf("") }
    var email       by remember { mutableStateOf("") }
    var isAdmin     by remember { mutableStateOf(false) }
    var role        by remember { mutableStateOf(AclRole.WRITER) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text  = "Ajouter un utilisateur",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
        )

        OutlinedTextField(
            value         = displayName,
            onValueChange = { displayName = it },
            label         = { Text("Nom affiché") },
            placeholder   = { Text("ex. Maman") },
            modifier      = Modifier.fillMaxWidth(),
            singleLine    = true
        )

        OutlinedTextField(
            value         = email,
            onValueChange = { email = it },
            label         = { Text("Email Google") },
            placeholder   = { Text("ex. maman@gmail.com") },
            modifier      = Modifier.fillMaxWidth(),
            singleLine    = true
        )

        AclRoleDropdown(selected = role, onSelected = { role = it })

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(checked = isAdmin, onCheckedChange = { isAdmin = it })
            Spacer(Modifier.width(8.dp))
            Column {
                Text(
                    "Administrateur",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                )
                Text(
                    "Accès au panneau d'administration",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) {
                Text("Annuler")
            }
            Button(
                onClick  = { onAdd(displayName, email, isAdmin, role) },
                modifier = Modifier.weight(1f),
                enabled  = displayName.isNotBlank() && email.isNotBlank()
            ) {
                Text("Ajouter")
            }
        }
    }
}

// =============================================================================
// EditUserForm — Formulaire de modification
// =============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditUserForm(
    user: AppUser,
    calendars: List<com.familyplanner.data.model.AppCalendar>,
    aclRules: List<com.familyplanner.data.model.AclRule>,
    onUpdateRole: (String, AclRole) -> Unit,
    onUpdateAdmin: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text  = "Modifier ${user.displayName}",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
        )
        Text(
            text  = user.googleEmail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        HorizontalDivider()

        // Statut admin
        var isAdmin by remember { mutableStateOf(user.isAdmin) }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked          = isAdmin,
                onCheckedChange  = { checked ->
                    isAdmin = checked
                    onUpdateAdmin(checked)
                }
            )
            Spacer(Modifier.width(8.dp))
            Text("Administrateur", style = MaterialTheme.typography.bodyMedium)
        }

        // Rôles par calendrier
        if (calendars.isNotEmpty()) {
            HorizontalDivider()
            Text(
                text  = "Rôles par calendrier",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
            )

            calendars.forEach { calendar ->
                val currentRule = aclRules.firstOrNull {
                    it.calendarId == calendar.calendarId && it.userId == user.userId
                }
                var currentRole by remember(currentRule) {
                    mutableStateOf(currentRule?.role ?: AclRole.WRITER)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text     = calendar.name,
                        modifier = Modifier.weight(1f),
                        style    = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.width(8.dp))
                    // Petit dropdown inline
                    var expanded by remember { mutableStateOf(false) }
                    ExposedDropdownMenuBox(
                        expanded         = expanded,
                        onExpandedChange = { expanded = it },
                        modifier         = Modifier.width(160.dp)
                    ) {
                        OutlinedTextField(
                            value         = aclRoleLabel(currentRole),
                            onValueChange = {},
                            readOnly      = true,
                            trailingIcon  = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                            modifier      = Modifier.fillMaxWidth().menuAnchor(),
                            textStyle     = MaterialTheme.typography.bodySmall
                        )
                        ExposedDropdownMenu(
                            expanded         = expanded,
                            onDismissRequest = { expanded = false }
                        ) {
                            listOf(AclRole.READER, AclRole.WRITER).forEach { role ->
                                DropdownMenuItem(
                                    text    = { Text(aclRoleLabel(role)) },
                                    onClick = {
                                        currentRole = role
                                        expanded = false
                                        onUpdateRole(calendar.calendarId, role)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Button(
            onClick  = onDismiss,
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)
        ) {
            Text("Fermer")
        }
    }
}

// =============================================================================
// AclRoleDropdown (réutilisable)
// =============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AclRoleDropdown(
    selected: AclRole,
    onSelected: (AclRole) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded         = expanded,
        onExpandedChange = { expanded = it }
    ) {
        OutlinedTextField(
            value         = aclRoleLabel(selected),
            onValueChange = {},
            readOnly      = true,
            label         = { Text("Rôle par défaut") },
            trailingIcon  = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier      = Modifier.fillMaxWidth().menuAnchor()
        )
        ExposedDropdownMenu(
            expanded         = expanded,
            onDismissRequest = { expanded = false }
        ) {
            listOf(AclRole.READER, AclRole.WRITER).forEach { role ->
                DropdownMenuItem(
                    text    = { Text(aclRoleLabel(role)) },
                    onClick = {
                        onSelected(role)
                        expanded = false
                    }
                )
            }
        }
    }
}

internal fun aclRoleLabel(role: AclRole): String = when (role) {
    AclRole.READER -> "Lecteur"
    AclRole.WRITER -> "Contributeur"
    AclRole.ADMIN  -> "Admin"
}
