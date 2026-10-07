package com.familyplanner.ui.admin

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Card
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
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
import com.familyplanner.data.model.Holiday
import com.familyplanner.data.model.HolidaySource
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DATE_FORMAT = DateTimeFormatter.ofPattern("EEE d MMM", Locale.FRENCH)

/** Congés collectifs, par année, et agenda public des jours fériés (§9.5). */
@Composable
fun HolidayManagementScreen(viewModel: AdminViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsState()
    val config = viewModel.config.collectAsState().value ?: return
    var editing by remember { mutableStateOf<Holiday?>(null) }

    LaunchedEffect(Unit) { viewModel.loadHolidays() }

    AdminScaffold(
        "Congés collectifs", onBack, state.busyMessage, state.error, state.info,
        floating = {
            ExtendedFloatingActionButton(
                onClick = { editing = Holiday("", LocalDate.now(), LocalDate.now(), HolidaySource.COLLECTIVE) },
                icon = { Icon(Icons.Default.Add, null) }, text = { Text("Nouveau") }
            )
        }
    ) {
        Text("Jours fériés officiels", style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            AdminViewModel.PUBLIC_HOLIDAY_CALENDARS.forEach { (id, label) ->
                FilterChip(
                    selected = config.meta.publicHolidaysCalId == id,
                    onClick = { viewModel.setPublicHolidaysCalendar(id) },
                    label = { Text(label) }, enabled = !state.busy
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { viewModel.loadHolidays(state.holidaysYear - 1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Année précédente") }
            Text("${state.holidaysYear}", style = MaterialTheme.typography.titleLarge)
            IconButton(onClick = { viewModel.loadHolidays(state.holidaysYear + 1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Année suivante") }
        }
        val holidays = state.holidays
        when {
            holidays == null -> Text("Chargement…")
            holidays.isEmpty() -> Text("Aucun congé collectif cette année.")
            else -> holidays.forEach { holiday ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(holiday.label, style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (holiday.start == holiday.endInclusive) holiday.start.format(DATE_FORMAT)
                            else "Du ${holiday.start.format(DATE_FORMAT)} au ${holiday.endInclusive.format(DATE_FORMAT)}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row {
                            TextButton(onClick = { editing = holiday }, enabled = !state.busy) { Text("Modifier") }
                            TextButton(onClick = { viewModel.deleteHoliday(holiday) }, enabled = !state.busy) { Text("Supprimer") }
                        }
                    }
                }
            }
        }
    }

    editing?.let { holiday ->
        HolidayDialog(holiday, onDismiss = { editing = null }, onConfirm = { editing = null; viewModel.saveHoliday(it) })
    }
}

/** Saisie d'une période : libellé, date de début, date de fin. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HolidayDialog(initial: Holiday, onDismiss: () -> Unit, onConfirm: (Holiday) -> Unit) {
    var label by remember { mutableStateOf(initial.label) }
    // Le sélecteur Material travaille en millisecondes UTC : conversion sans fuseau local.
    fun LocalDate.millis() = atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
    fun Long.date(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()
    val range = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initial.start.millis(),
        initialSelectedEndDateMillis = initial.endInclusive.millis()
    )
    val start = range.selectedStartDateMillis?.date()
    val end = (range.selectedEndDateMillis ?: range.selectedStartDateMillis)?.date()

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = { onConfirm(initial.copy(label = label.trim(), start = start!!, endInclusive = end!!)) },
                enabled = label.isNotBlank() && start != null && end != null
            ) { Text("Enregistrer") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    ) {
        OutlinedTextField(
            label, { label = it.take(60) }, label = { Text("Libellé (ex. Fermeture été)") }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
        )
        DateRangePicker(state = range, modifier = Modifier.height(460.dp), showModeToggle = false)
    }
}
