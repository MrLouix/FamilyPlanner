package com.familyplanner.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.model.AppConfig
import com.familyplanner.data.model.EventType
import com.familyplanner.data.model.TypeColors

/** Code du type sur sa couleur, comme dans les bandes de la grille. */
@Composable
fun TypeBadge(code: String, color: String, modifier: Modifier = Modifier) {
    val background = parseColor(color)
    Box(
        modifier.sizeIn(minWidth = 26.dp, minHeight = 22.dp).background(background, RoundedCornerShape(6.dp)).padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(code, color = contentColorFor(background), fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** « TT Télétravail » sur la couleur du type ; « Type inconnu » en gris si le type n'existe plus. */
@Composable
fun TypePill(type: EventType?, config: AppConfig) {
    val color = type?.let { parseColor(config.colorOf(it)) } ?: Color.Gray
    Row(
        Modifier.background(color, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val content = contentColorFor(color)
        if (type != null) {
            Text(type.displayCode, color = content, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.width(6.dp))
        }
        Text(type?.label ?: "Type inconnu", color = content, style = MaterialTheme.typography.labelLarge)
    }
}

/**
 * Création ou modification d'un type (assistant et administration) : libellé, code de 2
 * caractères, portée (tous les calendriers ou un seul) et couleur. Un type propre à un
 * calendrier prend une nuance de la couleur de ce calendrier.
 */
@Composable
fun TypeDialog(
    calendars: List<AppCalendar>,
    initial: EventType?,
    defaultColor: String,
    onConfirm: (label: String, code: String, calendarId: String?, color: String, shade: Int?) -> Unit,
    onDismiss: () -> Unit,
    initialLabel: String = "",
    initialCode: String = ""
) {
    var label by remember { mutableStateOf(initial?.label ?: initialLabel) }
    var code by remember { mutableStateOf(initial?.code ?: initialCode) }
    var calendarId by remember { mutableStateOf(initial?.calendarId) }
    var color by remember { mutableStateOf(initial?.color ?: defaultColor) }
    var shade by remember { mutableStateOf(initial?.shade ?: TypeColors.DEFAULT_SHADE) }
    val calendar = calendars.firstOrNull { it.googleCalendarId == calendarId }
    val shownColor = calendar?.let { TypeColors.shadeOf(it.color, shade) } ?: color
    val codeValid = TypeColors.isValidCode(code)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Nouveau type de journée" else "Modifier le type") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = label, onValueChange = { label = it.take(40) },
                    label = { Text("Libellé") }, singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = code, onValueChange = { code = TypeColors.truncateCode(it) },
                        label = { Text("Code (2 caractères)") }, singleLine = true,
                        supportingText = { Text("Lettre, chiffre, symbole ou emoji") },
                        isError = code.isNotEmpty() && !codeValid,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(12.dp))
                    TypeBadge(code.ifBlank { "?" }, shownColor, Modifier.size(width = 44.dp, height = 32.dp))
                }

                Text("S'applique à", style = MaterialTheme.typography.labelLarge)
                if (initial != null) {
                    // La portée d'un type existant ne change pas : ses saisies resteraient ailleurs.
                    Text(calendar?.name ?: "Tous les calendriers")
                } else {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = calendarId == null, onClick = { calendarId = null }, label = { Text("Tous les calendriers") })
                        calendars.forEach { cal ->
                            FilterChip(
                                selected = calendarId == cal.googleCalendarId,
                                onClick = { calendarId = cal.googleCalendarId },
                                label = { Text(cal.name) }, leadingIcon = { ColorDot(cal.color, size = 12) }
                            )
                        }
                    }
                }

                if (calendar == null) {
                    Text("Couleur", style = MaterialTheme.typography.labelLarge)
                    ColorPicker(color) { color = it }
                } else {
                    Text("Nuance de la couleur de « ${calendar.name} »", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TypeColors.shades(calendar.color).forEachIndexed { index, hex ->
                            Box(
                                Modifier.size(36.dp).background(parseColor(hex), CircleShape)
                                    .then(if (index == shade) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                                    .clickable { shade = index }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm(label.trim(), code, calendarId, if (calendar == null) color else shownColor, if (calendar == null) null else shade)
                },
                enabled = label.isNotBlank() && codeValid
            ) { Text(if (initial == null) "Créer" else "Enregistrer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    )
}
