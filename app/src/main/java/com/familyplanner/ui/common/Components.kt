package com.familyplanner.ui.common

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.familyplanner.data.google.EventMapper
import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.model.CalendarRole
import com.familyplanner.data.repository.FamilyAdminService
import com.familyplanner.data.repository.MemberAccess

/** Palette proposée pour les calendriers et les types. */
val PALETTE = listOf(
    "#4285F4", "#34A853", "#EA4335", "#FBBC05", "#9C27B0", "#FF5722",
    "#607D8B", "#009688", "#795548", "#E91E63", "#3F51B5", "#8BC34A"
)

/** Une couleur mal formée s'affiche en gris au lieu de faire planter l'écran (B18). */
fun parseColor(hex: String?): Color {
    if (hex == null || !EventMapper.isValidColor(hex)) return Color(0xFF9E9E9E)
    return Color(0xFF000000 or hex.substring(1).toLong(16))
}

/** Texte lisible sur un fond de la couleur donnée. */
fun contentColorFor(background: Color): Color {
    val luminance = 0.299 * background.red + 0.587 * background.green + 0.114 * background.blue
    return if (luminance > 0.6) Color.Black else Color.White
}

@Composable
fun ColorDot(color: String, modifier: Modifier = Modifier, size: Int = 16) {
    Box(modifier.size(size.dp).background(parseColor(color), CircleShape))
}

@Composable
fun ColorPicker(selected: String, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PALETTE.forEach { hex ->
            val isSelected = hex.equals(selected, ignoreCase = true)
            Box(
                Modifier
                    .size(36.dp)
                    .background(parseColor(hex), CircleShape)
                    .then(if (isSelected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                    .clickable { onSelect(hex) }
            )
        }
    }
}

/** Dialogue « nom + couleur », commun aux calendriers et aux types (assistant et administration). */
@Composable
fun NameColorDialog(
    title: String,
    nameLabel: String,
    initialName: String = "",
    initialColor: String = PALETTE.first(),
    confirmLabel: String = "Enregistrer",
    onConfirm: (name: String, color: String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var color by remember { mutableStateOf(initialColor) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name, onValueChange = { name = it.take(60) },
                    label = { Text(nameLabel) }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                ColorPicker(color) { color = it }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(name.trim(), color) }, enabled = name.isNotBlank()) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    )
}

/**
 * Invitation ou modification d'un membre (§9.5) : prénom, e-mail, admin, accès par calendrier.
 * [lockAdmin] empêche de rétrograder le dernier administrateur (§6.3).
 */
@Composable
fun MemberDialog(
    calendars: List<AppCalendar>,
    initial: MemberAccess?,
    existingEmails: Set<String>,
    lockAdmin: Boolean,
    onConfirm: (name: String, email: String, isAdmin: Boolean, roles: Map<String, CalendarRole?>) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf(initial?.user?.displayName.orEmpty()) }
    var email by remember { mutableStateOf(initial?.user?.googleEmail.orEmpty()) }
    var isAdmin by remember { mutableStateOf(initial?.isAdmin == true) }
    val owned = initial?.ownedCalendars.orEmpty()
    // Le créateur de la famille reste administrateur (propriétaire de l'agenda de config).
    val adminLocked = lockAdmin || initial?.isFamilyOwner == true
    val roles = remember {
        mutableStateMapOf<String, CalendarRole?>().apply {
            calendars.forEach { put(it.googleCalendarId, initial?.roles?.get(it.googleCalendarId)) }
        }
    }
    val normalizedEmail = email.trim().lowercase()
    val emailError = when {
        email.isBlank() -> null
        FamilyAdminService.validateEmail(email) != null -> "Adresse e-mail invalide"
        initial == null && normalizedEmail in existingEmails -> "Ce membre existe déjà"
        else -> null
    }
    val hasAccess = isAdmin || roles.values.any { it != null } || owned.isNotEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Inviter un membre" else "Modifier ${initial.user.displayName}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it.take(40) }, label = { Text("Prénom") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    email, { email = it }, label = { Text("Adresse Gmail") }, singleLine = true,
                    enabled = initial == null, isError = emailError != null,
                    supportingText = { emailError?.let { Text(it) } },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = isAdmin, onCheckedChange = { isAdmin = it }, enabled = !(adminLocked && isAdmin))
                    Text("Administrateur")
                }
                if (adminLocked && isAdmin) {
                    Text(
                        if (initial?.isFamilyOwner == true) "Créateur de la famille : il reste administrateur."
                        else "Dernier administrateur : il ne peut pas être rétrogradé.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (isAdmin) {
                    Text("Un administrateur a tous les droits sur tous les calendriers.", style = MaterialTheme.typography.bodySmall)
                } else {
                    Text("Accès par calendrier", style = MaterialTheme.typography.titleSmall)
                    calendars.forEach { cal ->
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                ColorDot(cal.color)
                                Spacer(Modifier.width(8.dp))
                                Text(cal.name)
                            }
                            // Calendrier créé par ce membre : Google le garde propriétaire.
                            if (cal.googleCalendarId in owned) {
                                Text("Propriétaire (créateur de ce calendrier)", style = MaterialTheme.typography.bodySmall)
                                return@Column
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                listOf(null to "Aucun", CalendarRole.READER to "Lecteur", CalendarRole.WRITER to "Éditeur").forEach { (role, label) ->
                                    FilterChip(
                                        selected = roles[cal.googleCalendarId] == role,
                                        onClick = { roles[cal.googleCalendarId] = role },
                                        label = { Text(label) }
                                    )
                                }
                            }
                        }
                    }
                    if (!hasAccess) Text("Donnez accès à au moins un calendrier.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name.trim(), normalizedEmail, isAdmin, roles.toMap()) },
                enabled = name.isNotBlank() && email.isNotBlank() && emailError == null && hasAccess
            ) { Text(if (initial == null) "Inviter" else "Enregistrer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    )
}

@Composable
fun LoadingBox(message: String? = null) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator()
            if (message != null) {
                Spacer(Modifier.height(16.dp))
                Text(message, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
fun MessageBox(message: String, actionLabel: String? = null, onAction: () -> Unit = {}, content: @Composable () -> Unit = {}) {
    Box(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(message, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
            if (actionLabel != null) Button(onClick = onAction) { Text(actionLabel) }
            content()
        }
    }
}

/** Feuille de partage Android avec le code d'invitation (§8.2). */
fun shareInvitation(context: Context, familyName: String, code: String) {
    val text = """
        Rejoins la famille « $familyName » sur FamilyPlanner.
        1. Installe l'application et connecte-toi avec l'adresse Gmail à laquelle je t'ai invité(e).
        2. Choisis « Rejoindre une famille ».
        3. Si la famille n'est pas trouvée automatiquement, colle ce code d'invitation :
        $code
    """.trimIndent()
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "Invitation FamilyPlanner")
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(intent, "Partager l'invitation").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
