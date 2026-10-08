package com.familyplanner.ui.calendar

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.model.BatchProgress
import com.familyplanner.data.model.ConflictStrategy
import com.familyplanner.data.model.AppConfig
import com.familyplanner.ui.common.TypeBadge
import com.familyplanner.ui.common.ColorDot
import java.time.format.DateTimeFormatter
import java.util.Locale

private val FAILURE_FORMAT = DateTimeFormatter.ofPattern("EEE d MMM", Locale.FRENCH)

/** Bandeau d'actions de la multi-sélection (§9.3). */
@Composable
fun MultiDayActionBar(
    state: BatchUiState,
    selectedCount: Int,
    calendars: List<AppCalendar>,
    config: AppConfig,
    viewModel: MonthlyCalendarViewModel
) {
    Surface(tonalElevation = 3.dp, shadowElevation = 6.dp) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 320.dp).verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (calendars.isEmpty()) {
                Text("Vous n'avez aucun calendrier en écriture.", color = MaterialTheme.colorScheme.error)
                return@Column
            }
            ChipRow("Calendrier") {
                calendars.forEach { cal ->
                    FilterChip(
                        selected = state.calendarId == cal.googleCalendarId,
                        onClick = { viewModel.setBatchCalendar(cal.googleCalendarId) },
                        label = { Text(cal.name) }, leadingIcon = { ColorDot(cal.color, size = 12) }
                    )
                }
            }
            ChipRow("Action") {
                FilterChip(selected = !state.clear, onClick = { viewModel.setBatchClear(false) }, label = { Text("Appliquer un type") })
                FilterChip(selected = state.clear, onClick = { viewModel.setBatchClear(true) }, label = { Text("Effacer") })
            }
            if (!state.clear) {
                ChipRow("Type") {
                    state.calendarId?.let { config.activeTypesFor(it) }.orEmpty().forEach { type ->
                        FilterChip(
                            selected = state.typeId == type.typeId,
                            onClick = { viewModel.setBatchType(type.typeId) },
                            label = { Text(type.label) }, leadingIcon = { TypeBadge(type.displayCode, config.colorOf(type)) }
                        )
                    }
                }
                ChipRow("Jour déjà saisi") {
                    FilterChip(selected = state.strategy == ConflictStrategy.REPLACE, onClick = { viewModel.setStrategy(ConflictStrategy.REPLACE) }, label = { Text("Remplacer") })
                    FilterChip(selected = state.strategy == ConflictStrategy.SKIP, onClick = { viewModel.setStrategy(ConflictStrategy.SKIP) }, label = { Text("Conserver l'existant") })
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = state.skipWeekends, onCheckedChange = viewModel::setSkipWeekends)
                Text("Ignorer les week-ends")
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = state.skipHolidays, onCheckedChange = viewModel::setSkipHolidays)
                Text("Ignorer fériés et congés collectifs")
            }
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (state.preparing) LinearProgressIndicator(Modifier.fillMaxWidth())
            Button(
                onClick = viewModel::preparePreview,
                enabled = selectedCount > 0 && !state.preparing && state.calendarId != null && (state.clear || state.typeId != null),
                modifier = Modifier.fillMaxWidth()
            ) { Text("Aperçu ($selectedCount jour(s))") }
        }
    }
}

@Composable
private fun ChipRow(label: String, content: @Composable () -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { content() }
    }
}

/** Aperçu, progression et rapport de l'opération. */
@Composable
fun BatchDialogs(state: BatchUiState, viewModel: MonthlyCalendarViewModel) {
    state.preview?.let { planned ->
        AlertDialog(
            onDismissRequest = viewModel::cancelPreview,
            title = { Text("Confirmer l'opération") },
            text = {
                Text(planned.summary() + if (planned.plan.total == 0) "\n\nAucun jour à modifier." else "")
            },
            confirmButton = { TextButton(onClick = viewModel::confirmBatch, enabled = planned.plan.total > 0) { Text("Confirmer") } },
            dismissButton = { TextButton(onClick = viewModel::cancelPreview) { Text("Annuler") } }
        )
    }
    when (val progress = state.progress) {
        is BatchProgress.Running -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Enregistrement en cours") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LinearProgressIndicator(
                        progress = { if (progress.total == 0) 1f else progress.processed.toFloat() / progress.total },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("${progress.processed} / ${progress.total}")
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = viewModel::cancelBatch) { Text("Annuler") } }
        )
        is BatchProgress.Done -> AlertDialog(
            onDismissRequest = viewModel::closeReport,
            title = { Text(if (progress.failed.isEmpty() && !state.cancelled) "Opération terminée" else "Opération incomplète") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (state.cancelled) Text("Opération annulée : ${progress.succeeded} jour(s) déjà traité(s) restent enregistrés.")
                    else Text("${progress.succeeded} réussi(s), ${progress.failed.size} échec(s)")
                    progress.failed.forEach { failure ->
                        Text("• ${failure.date.format(FAILURE_FORMAT)} : ${failure.reason}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                if (progress.failed.isNotEmpty()) TextButton(onClick = viewModel::retryFailures) { Text("Réessayer les échecs") }
                else TextButton(onClick = viewModel::closeReport) { Text("OK") }
            },
            dismissButton = {
                if (progress.failed.isNotEmpty()) TextButton(onClick = viewModel::closeReport) { Text("Fermer") }
            }
        )
        null -> Unit
    }
}
