package com.familyplanner.ui.calendar

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.familyplanner.data.model.AppEvent
import com.familyplanner.data.model.EventType
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/**
 * MonthlyCalendarScreen — Affichage mensuel avec grille 7x6 (jours de la semaine × semaines).
 *
 * Fonctionnalités :
 * - Navigation par swipe horizontal (gauche/droite) entre les mois
 * - Toolbar avec le mois/année courant, bouton "Aujourd'hui", mode multi-sélection
 * - Grille de 7 colonnes (lun-dim) affichant les jours du mois avec pastilles d'événements
 * - Mode multi-sélection : sélectionner plusieurs jours pour appliquer des actions
 * - MultiDayActionBar en bas (lors du mode multi-sélection)
 * - Gestion complète des états (Loading, Success, Error) via le ViewModel
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonthlyCalendarScreen(
    viewModel: MonthlyCalendarViewModel = hiltViewModel(),
    onEventTap: (AppEvent) -> Unit = {},
    onEmptyDayTap: (LocalDate) -> Unit = {},
    onNavigateToAdmin: () -> Unit = {},
    onNavigateToWeekSummary: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsState()
    val currentMonth by viewModel.currentMonth.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // =====================================================================
        // Toolbar — affichage du mois courant + navigation
        // =====================================================================
        TopAppBar(
            title = {
                Text(
                    text = formatMonthYear(currentMonth),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center
                )
            },
            navigationIcon = {
                IconButton(onClick = { viewModel.goToPreviousMonth() }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Mois précédent"
                    )
                }
            },
            actions = {
                IconButton(onClick = { viewModel.goToToday() }) {
                    Text(
                        text = "Aujourd'hui",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
                IconButton(onClick = { viewModel.toggleMultiSelect() }) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Mode multi-sélection"
                    )
                }
                IconButton(onClick = onNavigateToAdmin) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "Administration"
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.primary,
                titleContentColor = MaterialTheme.colorScheme.onPrimary,
                navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
                actionIconContentColor = MaterialTheme.colorScheme.onPrimary
            )
        )

        // =====================================================================
        // Contenu principal — selon l'état du ViewModel
        // =====================================================================
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            when (uiState) {
                is MonthlyCalendarUiState.Loading -> {
                    LoadingIndicator()
                }

                is MonthlyCalendarUiState.Success -> {
                    val state = uiState as MonthlyCalendarUiState.Success
                    CalendarGridContent(
                        state = state,
                        currentMonth = currentMonth,
                        viewModel = viewModel,
                        onEventTap = onEventTap,
                        onEmptyDayTap = onEmptyDayTap
                    )
                }

                is MonthlyCalendarUiState.Error -> {
                    val error = uiState as MonthlyCalendarUiState.Error
                    ErrorContent(
                        message = error.message,
                        onRetry = { viewModel.refresh() }
                    )
                }
            }
        }

        // =====================================================================
        // Action bar multi-sélection (en bas, si mode actif)
        // =====================================================================
        if (uiState is MonthlyCalendarUiState.Success) {
            val state = uiState as MonthlyCalendarUiState.Success
            if (state.isMultiSelect && state.selectedDates.isNotEmpty()) {
                MultiDayActionBar(
                    selectedDatesCount = state.selectedDates.size,
                    onCancel = { viewModel.clearSelection() },
                    onConfirm = {
                        // TODO : Intégrer avec le bottom sheet d'édition
                    }
                )
            }
        }
    }
}

// =============================================================================
// Composants auxiliaires
// =============================================================================

/**
 * Affichage de la grille mensuelle avec navigation par swipe.
 */
@Composable
fun CalendarGridContent(
    state: MonthlyCalendarUiState.Success,
    currentMonth: YearMonth,
    viewModel: MonthlyCalendarViewModel,
    onEventTap: (AppEvent) -> Unit,
    onEmptyDayTap: (LocalDate) -> Unit
) {
    val dayOfWeekLabels = listOf("Lun", "Mar", "Mer", "Jeu", "Ven", "Sam", "Dim")
    val calendarDays = buildCalendarDays(currentMonth, state.eventsByDate)

    // Détection du swipe horizontal pour navigation mois
    Column(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, dragAmount ->
                    change.consume()
                    when {
                        dragAmount > 100 -> viewModel.goToPreviousMonth() // Swipe droite
                        dragAmount < -100 -> viewModel.goToNextMonth()    // Swipe gauche
                    }
                }
            }
    ) {
        // En-tête des jours de la semaine (lun-dim)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            dayOfWeekLabels.forEach { day ->
                Text(
                    text = day,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        HorizontalDivider()

        // Grille des jours (7 colonnes)
        // Espacement uniforme de 8.dp pour cohérence visuelle
        LazyVerticalGrid(
            columns = GridCells.Fixed(7),
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
            contentPadding = PaddingValues(0.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(calendarDays) { day ->
                DayCell(
                    day = day,
                    state = state,
                    isSelected = day.date != null && day.date in state.selectedDates,
                    isMultiSelectMode = state.isMultiSelect,
                    onDateTap = { date ->
                        if (state.isMultiSelect) {
                            viewModel.toggleDateSelection(date)
                        } else {
                            onEmptyDayTap(date)
                        }
                    },
                    onEventTap = onEventTap
                )
            }
        }
    }
}

/**
 * Cellule d'un jour dans la grille.
 *
 * Affichage :
 * - Numéro du jour (ou vide si jour d'un autre mois)
 * - Pastilles colorées pour chaque événement du jour
 * - Fond coloré si sélectionné en mode multi-sélection
 * - Tap ou long-tap selon le contexte
 */
@Composable
fun DayCell(
    day: CalendarDay,
    state: MonthlyCalendarUiState.Success,
    isSelected: Boolean,
    isMultiSelectMode: Boolean,
    onDateTap: (LocalDate) -> Unit,
    onEventTap: (AppEvent) -> Unit
) {
    val cellBackgroundColor = when {
        isSelected && isMultiSelectMode ->
            MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)

        day.date != null && day.date == LocalDate.now() ->
            MaterialTheme.colorScheme.secondary.copy(alpha = 0.1f)

        else ->
            if (day.isCurrentMonth) {
                MaterialTheme.colorScheme.surface
            } else {
                MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)
            }
    }

    // Cellule du jour : Surface material 3 avec interaction cliquable
    // Taille minimale 48×48dp garantie via aspectRatio(1f) + padding parent
    Surface(
        modifier = Modifier
            .aspectRatio(1f)
            .clickable {
                if (day.date != null) {
                    onDateTap(day.date)
                }
            },
        color = cellBackgroundColor,
        shape = MaterialTheme.shapes.small,
        border = androidx.compose.material3.Stroke(
            width = if (isSelected) 2.dp else 0.dp,
            color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            // Numéro du jour
            Text(
                text = day.dayOfMonth?.toString() ?: "",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (day.date == LocalDate.now()) FontWeight.Bold else FontWeight.Normal
                ),
                color = if (day.isCurrentMonth) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                }
            )

            // Pastilles d'événements (max 3, overflow "...")
            if (day.date != null) {
                val events = state.eventsByDate[day.date] ?: emptyList()
                EventPastilles(
                    events = events,
                    eventTypes = state.eventTypes,
                    onEventTap = onEventTap
                )
            }
        }
    }
}

/**
 * Affiche jusqu'à 3 pastilles colorées d'événements pour un jour.
 * Si plus de 3 événements, affiche "..." en pastille grise.
 * Espacement compact : 2.dp pour optimiser l'affichage dans cellules réduites.
 */
@Composable
fun EventPastilles(
    events: List<AppEvent>,
    eventTypes: Map<String, EventType>,
    onEventTap: (AppEvent) -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        events.take(3).forEach { event ->
            val eventType = eventTypes[event.typeId]
            if (eventType != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .background(
                            color = Color(android.graphics.Color.parseColor(eventType.color)),
                            shape = MaterialTheme.shapes.extraSmall
                        )
                        .clickable { onEventTap(event) }
                )
            }
        }

        // Overflow : "..." en pastille grise
        if (events.size > 3) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .background(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        shape = MaterialTheme.shapes.extraSmall
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "...",
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = MaterialTheme.typography.labelSmall.fontSize,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/**
 * Barre d'actions pour le mode multi-sélection.
 * Affichée en bas de l'écran lorsque des jours sont sélectionnés.
 * Surface Material 3 avec boutons d'action ≥ 48dp de hauteur.
 */
@Composable
fun MultiDayActionBar(
    selectedDatesCount: Int,
    onCancel: () -> Unit,
    onConfirm: () -> Unit
) {
    // Surface Material 3 pour la barre d'actions
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        color = MaterialTheme.colorScheme.primaryContainer,
        shadowElevation = 8.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "$selectedDatesCount jour(s) sélectionné(s)",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )

            // Boutons d'actions avec hauteur min 48dp conforme Material 3
            Button(
                onClick = onCancel,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Text("Annuler")
            }

            Button(
                onClick = onConfirm,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Text("Confirmer")
            }
        }
    }
}

/**
 * Indicateur de chargement — écran Loading.
 */
@Composable
fun LoadingIndicator() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        CircularProgressIndicator(
            color = MaterialTheme.colorScheme.primary
        )
    }
}

/**
 * Affichage d'erreur — avec bouton "Réessayer".
 */
@Composable
fun ErrorContent(
    message: String,
    onRetry: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "⚠️ Erreur",
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.error
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onBackground
        )

        Spacer(modifier = Modifier.height(24.dp))

        Button(onClick = onRetry) {
            Text("Réessayer")
        }
    }
}

// =============================================================================
// Modèles et utilitaires
// =============================================================================

/**
 * Représente un jour dans la grille mensuelle.
 *
 * @param date        LocalDate du jour (null si jour d'un autre mois).
 * @param dayOfMonth  Numéro du jour (1-31, ou null).
 * @param isCurrentMonth  true si le jour appartient au mois affiché.
 */
data class CalendarDay(
    val date: LocalDate?,
    val dayOfMonth: Int?,
    val isCurrentMonth: Boolean
)

/**
 * Construit la liste des jours pour la grille mensuelle.
 *
 * Logique :
 * - La grille affiche 7 colonnes (lun-dim) et 6 lignes (max 42 jours)
 * - Complète les jours du mois précédent/suivant pour former des semaines complètes
 * - Marque isCurrentMonth=false pour les jours en dehors du mois affichage
 *
 * @param yearMonth   Le mois à afficher (ex. YearMonth.of(2026, 3))
 * @param eventsByDate  Mapa des événements par date (pour compter/afficher)
 */
fun buildCalendarDays(
    yearMonth: YearMonth,
    eventsByDate: Map<LocalDate, List<AppEvent>>
): List<CalendarDay> {
    val days = mutableListOf<CalendarDay>()

    val firstDay = yearMonth.atDay(1)
    val lastDay = yearMonth.atEndOfMonth()

    // Déterminer le décalage initial (1 = lundi, 7 = dimanche en ISO-8601)
    val startDayOfWeek = firstDay.dayOfWeek.value // 1 (lun) à 7 (dim)

    // Ajouter les jours du mois précédent
    val previousMonth = yearMonth.minusMonths(1)
    val lastDayPreviousMonth = previousMonth.atEndOfMonth()
    for (i in (startDayOfWeek - 1) downTo 1) {
        val date = lastDayPreviousMonth.minusDays((startDayOfWeek - 1 - i).toLong())
        days.add(
            CalendarDay(
                date = date,
                dayOfMonth = date.dayOfMonth,
                isCurrentMonth = false
            )
        )
    }

    // Ajouter les jours du mois courant
    for (day in 1..lastDay.dayOfMonth) {
        val date = yearMonth.atDay(day)
        days.add(
            CalendarDay(
                date = date,
                dayOfMonth = day,
                isCurrentMonth = true
            )
        )
    }

    // Ajouter les jours du mois suivant pour compléter la grille
    val totalCells = days.size
    val remainingCells = (6 * 7) - totalCells // 42 cellules total pour 6 semaines

    val nextMonth = yearMonth.plusMonths(1)
    for (day in 1..remainingCells) {
        val date = nextMonth.atDay(day)
        days.add(
            CalendarDay(
                date = date,
                dayOfMonth = day,
                isCurrentMonth = false
            )
        )
    }

    return days
}

/**
 * Formatte un YearMonth en string lisible : "Mars 2026", "January 2024", etc.
 */
fun formatMonthYear(yearMonth: YearMonth): String {
    val monthName = yearMonth.month.getDisplayName(
        TextStyle.FULL_STANDALONE,
        Locale.FRENCH
    )
    return "$monthName ${yearMonth.year}"
}

// =============================================================================
// Extension pour afficher Border/Stroke dans Surface
// =============================================================================

/**
 * Classe pour représenter un stroke/border Material 3.
 * (Support simplifié pour les besoins de la sélection)
 */
class Stroke(val width: androidx.compose.ui.unit.Dp, val color: androidx.compose.ui.graphics.Color)
