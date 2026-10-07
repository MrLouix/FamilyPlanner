package com.familyplanner.ui.summary

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.familyplanner.data.model.HolidaySource
import com.familyplanner.ui.common.ColorDot
import com.familyplanner.ui.common.LoadingBox
import com.familyplanner.ui.common.OfflineBanner
import com.familyplanner.ui.common.parseColor
import com.familyplanner.ui.day.DaySheet
import com.familyplanner.ui.day.DaySheetViewModel
import com.familyplanner.ui.day.TypePill
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private val DAY_FORMAT = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRENCH)

/** Récapitulatif des 7 prochains jours (§9.4). Un tap sur un jour ouvre la feuille du jour. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeekSummaryScreen(
    onBack: () -> Unit,
    viewModel: WeekSummaryViewModel = hiltViewModel(),
    dayViewModel: DaySheetViewModel = hiltViewModel()
) {
    val context = viewModel.context.collectAsState().value ?: return LoadingBox()
    val months by viewModel.months.collectAsState()
    val status by viewModel.status.collectAsState()
    val openDate = dayViewModel.state.collectAsState().value.date
    val days = viewModel.days

    LaunchedEffect(context.offline, context.session) { viewModel.load() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("7 prochains jours") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour") } }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (context.offline) OfflineBanner(months[YearMonth.now()]?.loadedAtEpochMs)
            status.error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(8.dp)) }
            PullToRefreshBox(isRefreshing = status.loading, onRefresh = { viewModel.load(force = true) }) {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(days) { date -> DayCard(date, context, months[YearMonth.from(date)]) { dayViewModel.open(date) } }
                }
            }
        }
    }

    if (openDate != null) {
        DaySheet(dayViewModel, context.config, context.visibleCalendars, months[YearMonth.from(openDate)], context.offline)
    }
}

@Composable
private fun DayCard(
    date: LocalDate,
    context: com.familyplanner.ui.calendar.PlanningContext,
    data: com.familyplanner.data.planning.MonthData?,
    onClick: () -> Unit
) {
    val isToday = date == LocalDate.now()
    Card(
        Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = if (isToday) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer) else CardDefaults.cardColors()
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                date.format(DAY_FORMAT).replaceFirstChar { it.titlecase(Locale.FRENCH) } + if (isToday) " (aujourd'hui)" else "",
                style = MaterialTheme.typography.titleMedium
            )
            data?.holidaysOn(date)?.forEach { holiday ->
                Text(
                    (if (holiday.source == HolidaySource.PUBLIC) "Férié : " else "Congé collectif : ") + holiday.label,
                    color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.bodySmall
                )
            }
            if (data == null) {
                Text("…", style = MaterialTheme.typography.bodySmall)
                return@Column
            }
            val lines = context.visibleCalendars.mapNotNull { cal -> data.event(cal.googleCalendarId, date)?.let { cal to it } }
            if (lines.isEmpty()) Text("Aucune saisie", style = MaterialTheme.typography.bodySmall)
            lines.forEach { (calendar, event) ->
                val type = context.config.typeById(event.typeId)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ColorDot(calendar.color, size = 10)
                    Spacer(Modifier.width(6.dp))
                    Text(calendar.name, Modifier.width(96.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    TypePill(type?.label ?: "Type inconnu", if (type != null) parseColor(type.color) else Color.Gray)
                    if (event.note.isNotBlank()) {
                        Spacer(Modifier.width(8.dp))
                        Text(event.note, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
