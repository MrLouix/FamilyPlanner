package com.familyplanner.ui.calendar

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import com.familyplanner.data.model.HolidaySource
import com.familyplanner.ui.common.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.model.AppConfig
import com.familyplanner.data.planning.MonthData
import com.familyplanner.ui.common.parseColor
import java.time.LocalDate
import java.time.YearMonth

private val WEEK_DAYS = listOf("L", "M", "M", "J", "V", "S", "D")

/** Repère des vacances scolaires, en haut de la case. */
val SCHOOL_HOLIDAY_COLOR = Color(0xFFFFA000)

/** Bande d'un calendrier : couleur du type, et son code si la hauteur le permet. */
@Composable
private fun Band(color: Color, code: String, modifier: Modifier) {
    BoxWithConstraints(modifier.background(color), contentAlignment = Alignment.Center) {
        val size = with(LocalDensity.current) { (maxHeight * 0.8f).toSp() }
        if (size.value >= 6f) {
            Text(
                code,
                color = contentColorFor(color),
                fontSize = if (size.value > 12f) 12.sp else size,
                lineHeight = if (size.value > 12f) 12.sp else size,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                style = LocalTextStyle.current.copy(platformStyle = PlatformTextStyle(includeFontPadding = false))
            )
        }
    }
}

/** Au-delà, la dernière bande affiche « +n » (§9.1). */
private const val MAX_BANDS = 4

/**
 * Grille d'un mois. Chaque case : numéro du jour en haut, puis une bande par calendrier visible,
 * toujours à la même position, remplie de la couleur du type saisi (§9.1).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MonthGrid(
    month: YearMonth,
    config: AppConfig,
    calendars: List<AppCalendar>,
    dataFor: (LocalDate) -> MonthData?,
    selected: Set<LocalDate>,
    today: LocalDate,
    onTap: (LocalDate) -> Unit,
    onLongPress: (LocalDate) -> Unit,
    modifier: Modifier = Modifier
) {
    val days = buildCalendarDays(month)
    Column(modifier.fillMaxSize().padding(horizontal = 4.dp)) {
        Row(Modifier.fillMaxWidth()) {
            WEEK_DAYS.forEach {
                Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
            }
        }
        days.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth().weight(1f)) {
                week.forEach { day ->
                    DayCell(
                        day = day,
                        config = config,
                        calendars = calendars,
                        data = dataFor(day.date),
                        isToday = day.date == today,
                        isSelected = day.date in selected,
                        onTap = { onTap(day.date) },
                        onLongPress = { onLongPress(day.date) },
                        modifier = Modifier.weight(1f).fillMaxSize().padding(2.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DayCell(
    day: CalendarDay,
    config: AppConfig,
    calendars: List<AppCalendar>,
    data: MonthData?,
    isToday: Boolean,
    isSelected: Boolean,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier
) {
    val holidays = data?.holidaysOn(day.date).orEmpty()
    // Fériés et congés collectifs d'un côté, vacances scolaires (non chômées) de l'autre.
    val isHoliday = holidays.any { it.source != HolidaySource.SCHOOL }
    val isSchoolHoliday = holidays.any { it.source == HolidaySource.SCHOOL }
    val shape = RoundedCornerShape(6.dp)
    val border = when {
        isSelected -> Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape)
        isHoliday -> Modifier.border(1.dp, MaterialTheme.colorScheme.tertiary, shape)
        else -> Modifier.border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, shape)
    }
    Column(
        modifier
            .alpha(if (day.isCurrentMonth) 1f else 0.4f)
            .clip(shape)
            .then(border)
            .background(MaterialTheme.colorScheme.surface)
            .combinedClickable(onClick = onTap, onLongClick = onLongPress)
    ) {
        // Numéro du jour : aujourd'hui en pastille pleine, férié / congé en couleur dédiée.
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            val numberColor = when {
                isToday -> MaterialTheme.colorScheme.onPrimary
                isHoliday -> MaterialTheme.colorScheme.tertiary
                else -> MaterialTheme.colorScheme.onSurface
            }
            Box(
                Modifier.size(24.dp).then(if (isToday) Modifier.background(MaterialTheme.colorScheme.primary, CircleShape) else Modifier),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "${day.dayOfMonth}", color = numberColor, fontSize = 13.sp,
                    fontWeight = if (isToday || isHoliday) FontWeight.Bold else FontWeight.Normal
                )
            }
            if (isHoliday) {
                Box(Modifier.align(Alignment.TopEnd).padding(3.dp).size(5.dp).background(MaterialTheme.colorScheme.tertiary, CircleShape))
            }
            if (isSchoolHoliday) {
                Box(Modifier.align(Alignment.TopCenter).fillMaxWidth().height(3.dp).background(SCHOOL_HOLIDAY_COLOR))
            }
        }
        // Bandes : environ les deux tiers de la case.
        Column(Modifier.fillMaxWidth().weight(2f)) {
            val overflow = calendars.size > MAX_BANDS
            val shown = if (overflow) calendars.take(MAX_BANDS - 1) else calendars
            shown.forEach { calendar ->
                val event = data?.event(calendar.googleCalendarId, day.date)
                if (event == null) {
                    Box(Modifier.fillMaxWidth().weight(1f))
                } else {
                    val type = config.typeById(event.typeId)
                    Band(
                        color = type?.let { parseColor(config.colorOf(it)) } ?: Color.Gray,
                        code = type?.displayCode ?: "?",
                        modifier = Modifier.fillMaxWidth().weight(1f)
                    )
                }
            }
            if (overflow) {
                val more = calendars.drop(MAX_BANDS - 1).count { data?.event(it.googleCalendarId, day.date) != null }
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    if (more > 0) Text("+$more", fontSize = 9.sp, lineHeight = 9.sp)
                }
            }
        }
    }
}
