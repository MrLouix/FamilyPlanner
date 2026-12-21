package com.familyplanner.ui.calendar

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import com.familyplanner.ui.common.AboutDialog
import com.familyplanner.ui.common.contentColorFor
import com.familyplanner.ui.common.parseColor
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.planning.MonthData
import com.familyplanner.ui.common.ColorDot
import com.familyplanner.ui.common.LoadingBox
import com.familyplanner.ui.common.OfflineBanner
import com.familyplanner.ui.day.DaySheet
import com.familyplanner.ui.day.DaySheetViewModel
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

private const val PAGE_COUNT = 2401
private const val CENTER_PAGE = 1200

/** Vue mensuelle, écran principal (§9.1). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonthlyCalendarScreen(
    onOpenAdmin: () -> Unit,
    onOpenSummary: () -> Unit,
    onSignOut: () -> Unit,
    onSwitchFamily: () -> Unit,
    viewModel: MonthlyCalendarViewModel = hiltViewModel(),
    dayViewModel: DaySheetViewModel = hiltViewModel()
) {
    val ctx by viewModel.context.collectAsState()
    val status by viewModel.status.collectAsState()
    val months by viewModel.months.collectAsState()
    val cleared by dayViewModel.cleared.collectAsState()
    val selection by viewModel.selection.collectAsState()
    val batch by viewModel.batch.collectAsState()
    val context = ctx ?: return LoadingBox()

    val baseMonth = remember { YearMonth.now() }
    val pagerState = rememberPagerState(initialPage = CENTER_PAGE + (status.month.year * 12 + status.month.monthValue - baseMonth.year * 12 - baseMonth.monthValue)) { PAGE_COUNT }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var showFilter by remember { mutableStateOf(false) }
    var showAccount by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }
    val today = LocalDate.now()

    fun monthOf(page: Int): YearMonth = baseMonth.plusMonths((page - CENTER_PAGE).toLong())
    fun dataFor(date: LocalDate): MonthData? = months[YearMonth.from(date)]

    // Le swipe est géré par le pager : un mois par geste, quelle que soit sa vitesse (B17).
    LaunchedEffect(pagerState.settledPage) { viewModel.showMonth(monthOf(pagerState.settledPage)) }
    LifecycleResumeEffect(Unit) {
        viewModel.onResume()
        onPauseOrDispose { }
    }

    // « Jour effacé – Annuler » pendant 5 secondes (§9.2)
    LaunchedEffect(cleared) {
        val day = cleared ?: return@LaunchedEffect
        val result = snackbar.showSnackbar("Jour effacé", actionLabel = "Annuler", duration = SnackbarDuration.Indefinite)
        if (result == SnackbarResult.ActionPerformed) dayViewModel.undoClear() else dayViewModel.consumeCleared()
    }
    LaunchedEffect(cleared) {
        if (cleared != null) {
            kotlinx.coroutines.delay(5_000)
            snackbar.currentSnackbarData?.dismiss()
        }
    }

    // Sortie de la multi-sélection par le geste retour (§9.3)
    BackHandler(enabled = selection.active) { viewModel.exitSelection() }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            if (selection.active) {
                MultiDayActionBar(batch, selection.dates.size, context.writableCalendars, context.config, viewModel)
            }
        },
        topBar = {
            if (selection.active) {
                // Mode visible : la barre d'outils change d'aspect.
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    navigationIcon = {
                        IconButton(onClick = viewModel::exitSelection) { Icon(Icons.Default.Close, "Quitter la sélection") }
                    },
                    title = {
                        Column {
                            Text("${selection.dates.size} jour(s) sélectionné(s)", style = MaterialTheme.typography.titleMedium)
                            Text(formatMonthYear(monthOf(pagerState.currentPage)), style = MaterialTheme.typography.bodySmall)
                        }
                    },
                    actions = {
                        IconButton(onClick = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) } }) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Mois précédent")
                        }
                        IconButton(onClick = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) } }) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Mois suivant")
                        }
                    }
                )
            } else TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) } }) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Mois précédent")
                        }
                        // Toucher le mois ramène à aujourd'hui
                        Text(
                            formatMonthYear(monthOf(pagerState.currentPage)),
                            style = MaterialTheme.typography.titleMedium, maxLines = 1, softWrap = false,
                            modifier = Modifier.clickable { scope.launch { pagerState.animateScrollToPage(CENTER_PAGE) } }
                        )
                        IconButton(onClick = { scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) } }) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Mois suivant")
                        }
                    }
                },
                actions = {
                    if (context.writableCalendars.isNotEmpty() && !context.offline) {
                        IconButton(onClick = { viewModel.enterSelection() }) { Icon(Icons.Default.CheckCircle, "Multi-sélection") }
                    }
                    IconButton(onClick = onOpenSummary) { Icon(Icons.Default.DateRange, "7 prochains jours") }
                    if (context.session.isAdmin) IconButton(onClick = onOpenAdmin) { Icon(Icons.Default.Settings, "Administration") }
                    Box {
                        IconButton(onClick = { showAccount = true }) { Icon(Icons.Default.AccountCircle, "Compte") }
                        DropdownMenu(expanded = showAccount, onDismissRequest = { showAccount = false }) {
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(context.session.user.displayName, style = MaterialTheme.typography.titleSmall)
                                        Text(if (context.session.isAdmin) "Administrateur" else "Membre", style = MaterialTheme.typography.bodySmall)
                                        Text(context.config.meta.familyName, style = MaterialTheme.typography.bodySmall)
                                    }
                                },
                                onClick = {}, enabled = false
                            )
                            HorizontalDivider()
                            DropdownMenuItem(text = { Text("Calendriers affichés…") }, onClick = { showAccount = false; showFilter = true })
                            // La liste des familles se lit en ligne
                            if (!context.offline) {
                                DropdownMenuItem(text = { Text("Changer de famille") }, onClick = { showAccount = false; onSwitchFamily() })
                            }
                            DropdownMenuItem(text = { Text("À propos") }, onClick = { showAccount = false; showAbout = true })
                            DropdownMenuItem(text = { Text("Se déconnecter") }, onClick = { showAccount = false; onSignOut() })
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (context.offline) OfflineBanner(months[status.month]?.loadedAtEpochMs)
            if (status.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            status.error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(8.dp)) }
            val failed = months[status.month]?.failedCalendars.orEmpty()
            if (failed.isNotEmpty()) {
                val names = context.calendars.filter { it.googleCalendarId in failed }.joinToString { it.name }
                Text("Inaccessible : $names", color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 8.dp))
            }
            if (status.unavailableOffline) {
                Text("Données indisponibles hors ligne", Modifier.padding(8.dp), color = MaterialTheme.colorScheme.error)
            }
            if (context.visibleCalendars.isEmpty()) {
                Text("Aucun calendrier affiché. Modifiez le filtre ou demandez un accès à l'administrateur.", Modifier.padding(16.dp))
            }
            CalendarLegend(
                calendars = context.calendars,
                hiddenIds = context.hiddenIds,
                showSchool = context.config.meta.schoolZone != null,
                onToggle = { id ->
                    viewModel.setHidden(if (id in context.hiddenIds) context.hiddenIds - id else context.hiddenIds + id)
                }
            )
            PullToRefreshBox(
                isRefreshing = status.loading,
                onRefresh = viewModel::refresh,
                modifier = Modifier.weight(1f)
            ) {
                HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 0) { page ->
                    MonthGrid(
                        month = monthOf(page),
                        calendars = context.visibleCalendars,
                        bandStyles = context.bandStyles,
                        months = months,
                        selected = selection.dates,
                        today = today,
                        onTap = { if (selection.active) viewModel.toggle(it) else dayViewModel.open(it) },
                        onLongPress = {
                            when {
                                selection.active -> viewModel.selectRangeTo(it)
                                context.writableCalendars.isNotEmpty() && !context.offline -> viewModel.enterSelection(it)
                                else -> dayViewModel.open(it)
                            }
                        }
                    )
                }
            }
        }
    }

    BatchDialogs(batch, viewModel)

    val openDate = dayViewModel.state.collectAsState().value.date
    if (openDate != null) {
        DaySheet(
            viewModel = dayViewModel,
            config = context.config,
            calendars = context.visibleCalendars,
            monthData = dataFor(openDate),
            offline = context.offline
        )
    }

    if (showAbout) AboutDialog(onDismiss = { showAbout = false })

    if (showFilter) {
        CalendarFilterDialog(
            calendars = context.calendars,
            hidden = context.hiddenIds,
            onConfirm = { viewModel.setHidden(it); showFilter = false },
            onDismiss = { showFilter = false }
        )
    }
}

/**
 * Légende en haut de l'écran, qui sert aussi de filtre : une pastille par calendrier accessible.
 * Visible : pleine, à sa couleur, numérotée dans l'ordre des bandes (de haut en bas). Masqué :
 * même forme, vide, bordée de sa couleur. Toucher une pastille affiche ou masque le calendrier,
 * comme le menu « Calendriers affichés » (même préférence locale).
 */
@Composable
private fun CalendarLegend(
    calendars: List<AppCalendar>,
    hiddenIds: Set<String>,
    showSchool: Boolean,
    onToggle: (String) -> Unit
) {
    if (calendars.isEmpty()) return
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        var bandNumber = 0
        calendars.forEach { calendar ->
            val visible = calendar.googleCalendarId !in hiddenIds
            val color = parseColor(calendar.color)
            val shape = RoundedCornerShape(8.dp)
            val label = if (visible) "${++bandNumber}  ${calendar.name}" else calendar.name
            Text(
                label,
                color = if (visible) contentColorFor(color) else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier
                    .clip(shape)
                    .then(if (visible) Modifier.background(color, shape) else Modifier.border(2.dp, color, shape))
                    .toggleable(value = visible, role = Role.Switch, onValueChange = { onToggle(calendar.googleCalendarId) })
                    .semantics { stateDescription = if (visible) "affiché" else "masqué" }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }
        if (showSchool) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(16.dp).height(4.dp).background(SCHOOL_HOLIDAY_COLOR))
                Spacer(Modifier.width(4.dp))
                Text("Vacances scolaires", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** Filtre des calendriers affichés : préférence locale à l'appareil (§9.1). */
@Composable
private fun CalendarFilterDialog(
    calendars: List<AppCalendar>,
    hidden: Set<String>,
    onConfirm: (Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    var current by remember { mutableStateOf(hidden) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Calendriers affichés") },
        text = {
            Column {
                calendars.forEach { cal ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = cal.googleCalendarId !in current,
                            onCheckedChange = { shown -> current = if (shown) current - cal.googleCalendarId else current + cal.googleCalendarId }
                        )
                        ColorDot(cal.color)
                        Spacer(Modifier.width(8.dp))
                        Text(cal.name)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(current) }) { Text("Valider") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    )
}
