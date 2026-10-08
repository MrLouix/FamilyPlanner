package com.familyplanner.ui.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import com.familyplanner.data.holidays.SchoolHolidaysSource
import com.familyplanner.data.model.Holiday
import com.familyplanner.data.model.HolidaySource
import com.familyplanner.ui.calendar.SCHOOL_HOLIDAY_COLOR
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DATE_FORMAT = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.FRENCH)

/**
 * Congés collectifs (modifiables), vacances scolaires de la zone choisie et jours fériés
 * officiels (lecture seule), par année (§9.5).
 */
@Composable
fun HolidayManagementScreen(viewModel: AdminViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsState()
    val config = viewModel.config.collectAsState().value ?: return
    var editing by remember { mutableStateOf<Holiday?>(null) }
    var deleting by remember { mutableStateOf<Holiday?>(null) }

    LaunchedEffect(Unit) { viewModel.loadHolidays() }

    AdminScaffold(
        "Congés et vacances", onBack, state.busyMessage, state.error, state.info,
        floating = {
            ExtendedFloatingActionButton(
                onClick = { editing = Holiday("", LocalDate.now(), LocalDate.now(), HolidaySource.COLLECTIVE) },
                icon = { Icon(Icons.Default.Add, null) }, text = { Text("Congé collectif") }
            )
        }
    ) {
        Text("Vacances scolaires", style = MaterialTheme.typography.titleMedium)
        Text("Les vacances de la zone choisie sont importées depuis le calendrier officiel de l'Éducation nationale.", style = MaterialTheme.typography.bodySmall)
        ChipRow {
            (SchoolHolidaysSource.ZONES.map { it to "Zone $it" } + (null to "Aucune")).forEach { (zone, label) ->
                FilterChip(
                    selected = config.meta.schoolZone == zone,
                    onClick = { if (config.meta.schoolZone != zone) viewModel.setSchoolZone(zone) },
                    label = { Text(label) }, enabled = !state.busy
                )
            }
        }
        if (config.meta.schoolZone != null) {
            TextButton(onClick = { viewModel.setSchoolZone(config.meta.schoolZone) }, enabled = !state.busy) {
                Text("Mettre à jour les vacances de la zone ${config.meta.schoolZone}")
            }
        }

        Text("Jours fériés officiels", style = MaterialTheme.typography.titleMedium)
        ChipRow {
            AdminViewModel.PUBLIC_HOLIDAY_CALENDARS.forEach { (id, label) ->
                FilterChip(
                    selected = config.meta.publicHolidaysCalId == id,
                    onClick = { viewModel.setPublicHolidaysCalendar(id) },
                    label = { Text(label) }, enabled = !state.busy
                )
            }
        }
        HorizontalDivider()

        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { viewModel.loadHolidays(state.holidaysYear - 1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Année précédente") }
            Text("${state.holidaysYear}", style = MaterialTheme.typography.titleLarge)
            IconButton(onClick = { viewModel.loadHolidays(state.holidaysYear + 1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Année suivante") }
        }
        val holidays = state.holidays
        if (holidays == null) {
            Text("Chargement…")
            return@AdminScaffold
        }

        Text("Congés collectifs", style = MaterialTheme.typography.titleSmall)
        val collective = holidays.filter { it.source == HolidaySource.COLLECTIVE }
        if (collective.isEmpty()) Text("Aucun congé collectif cette année. Ajoutez-en avec le bouton « Congé collectif ».", style = MaterialTheme.typography.bodySmall)
        collective.forEach { holiday ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    Text(holiday.label, style = MaterialTheme.typography.titleMedium)
                    Text(periodText(holiday), style = MaterialTheme.typography.bodySmall)
                    Row {
                        TextButton(onClick = { editing = holiday }, enabled = !state.busy) { Text("Modifier") }
                        TextButton(onClick = { deleting = holiday }, enabled = !state.busy) { Text("Supprimer") }
                    }
                }
            }
        }

        val school = holidays.filter { it.source == HolidaySource.SCHOOL }
        if (school.isNotEmpty()) {
            Text("Vacances scolaires (zone ${config.meta.schoolZone ?: "?"})", style = MaterialTheme.typography.titleSmall)
            school.forEach { holiday -> ReadOnlyLine(holiday, marker = true) }
        }

        val public = holidays.filter { it.source == HolidaySource.PUBLIC }
        if (public.isNotEmpty()) {
            Text("Jours fériés", style = MaterialTheme.typography.titleSmall)
            public.forEach { holiday -> ReadOnlyLine(holiday, marker = false) }
        }
    }

    editing?.let { holiday ->
        HolidayDialog(holiday, onDismiss = { editing = null }, onConfirm = { editing = null; viewModel.saveHoliday(it) })
    }
    deleting?.let { holiday ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Supprimer « ${holiday.label} » ?") },
            text = { Text(periodText(holiday)) },
            confirmButton = { TextButton(onClick = { deleting = null; viewModel.deleteHoliday(holiday) }) { Text("Supprimer") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Annuler") } }
        )
    }
}

@Composable
private fun ChipRow(content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { content() }
}

@Composable
private fun ReadOnlyLine(holiday: Holiday, marker: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (marker) {
            Box(Modifier.width(12.dp).height(4.dp).background(SCHOOL_HOLIDAY_COLOR))
            Spacer(Modifier.width(8.dp))
        }
        Column {
            Text(holiday.label, style = MaterialTheme.typography.bodyMedium)
            Text(periodText(holiday), style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun periodText(holiday: Holiday): String =
    if (holiday.start == holiday.endInclusive) holiday.start.format(DATE_FORMAT)
    else "Du ${holiday.start.format(DATE_FORMAT)} au ${holiday.endInclusive.format(DATE_FORMAT)}"

/**
 * Saisie d'un congé collectif : libellé, date de début, date de fin. Le bouton indique ce qui
 * manque au lieu de rester grisé sans explication.
 */
@Composable
private fun HolidayDialog(initial: Holiday, onDismiss: () -> Unit, onConfirm: (Holiday) -> Unit) {
    var label by remember { mutableStateOf(initial.label) }
    var start by remember { mutableStateOf(initial.start) }
    var end by remember { mutableStateOf(initial.endInclusive) }
    var picking by remember { mutableStateOf<String?>(null) }
    val problem = when {
        label.isBlank() -> "Saisissez un libellé."
        end.isBefore(start) -> "La fin doit être après le début."
        else -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.googleEventId == null) "Nouveau congé collectif" else "Modifier le congé") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    label, { label = it.take(60) }, label = { Text("Libellé (ex. Fermeture été)") },
                    singleLine = true, modifier = Modifier.fillMaxWidth()
                )
                Text("Du", style = MaterialTheme.typography.labelLarge)
                OutlinedButton(onClick = { picking = "start" }, modifier = Modifier.fillMaxWidth()) { Text(start.format(DATE_FORMAT)) }
                Text("Au (inclus)", style = MaterialTheme.typography.labelLarge)
                OutlinedButton(onClick = { picking = "end" }, modifier = Modifier.fillMaxWidth()) { Text(end.format(DATE_FORMAT)) }
                problem?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(initial.copy(label = label.trim(), start = start, endInclusive = end)) },
                enabled = problem == null
            ) { Text("Enregistrer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    )

    when (picking) {
        "start" -> DateDialog(start, onDismiss = { picking = null }) {
            start = it
            if (end.isBefore(it)) end = it
            picking = null
        }
        "end" -> DateDialog(end, onDismiss = { picking = null }) {
            end = it
            picking = null
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateDialog(initial: LocalDate, onDismiss: () -> Unit, onPicked: (LocalDate) -> Unit) {
    // Le sélecteur Material travaille en millisecondes UTC : conversion sans fuseau local.
    val state = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { onPicked(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) } ?: onDismiss()
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    ) {
        DatePicker(state = state, showModeToggle = false)
    }
}
