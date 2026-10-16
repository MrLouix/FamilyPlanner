package com.familyplanner.ui.calendar

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.model.AppConfig
import com.familyplanner.data.model.HolidaySource
import com.familyplanner.data.planning.MonthData
import com.familyplanner.ui.common.contentColorFor
import com.familyplanner.ui.common.parseColor
import java.time.LocalDate
import java.time.YearMonth

private val WEEK_DAYS = listOf("L", "M", "M", "J", "V", "S", "D")

/** Repère des vacances scolaires, en haut de la case. */
val SCHOOL_HOLIDAY_COLOR = Color(0xFFFFA000)

/** Au-delà, la dernière bande affiche « +n » (§9.1). */
private const val MAX_BANDS = 4

/** Apparence d'une bande : couleur du type, couleur du texte et code. */
@Immutable
data class BandStyle(val color: Color, val contentColor: Color, val code: String)

/** Type inconnu de la config (supprimé entre-temps, par exemple). */
private val UNKNOWN_TYPE = BandStyle(Color.Gray, contentColorFor(Color.Gray), "?")

/**
 * Style de chaque type, calculé une fois par config plutôt qu'à chaque case et chaque
 * recomposition (recherche du type et du calendrier, nuance, lecture de la couleur).
 */
fun bandStylesOf(config: AppConfig): Map<String, BandStyle> =
    // À identifiant égal, le premier type l'emporte, comme dans AppConfig.typeById.
    config.eventTypes.asReversed().associate { type ->
        val color = parseColor(config.colorOf(type))
        type.typeId to BandStyle(color, contentColorFor(color), type.displayCode)
    }

/**
 * Grille d'un mois. Chaque case : numéro du jour en haut, puis une bande par calendrier visible,
 * toujours à la même position, remplie de la couleur du type saisi (§9.1).
 */
@Composable
fun MonthGrid(
    month: YearMonth,
    calendars: List<AppCalendar>,
    bandStyles: Map<String, BandStyle>,
    /** Mois chargés : les cases des mois voisins lisent les données de leur propre mois. */
    months: Map<YearMonth, MonthData>,
    selected: Set<LocalDate>,
    today: LocalDate,
    onTap: (LocalDate) -> Unit,
    onLongPress: (LocalDate) -> Unit,
    modifier: Modifier = Modifier
) {
    val days = remember(month) { buildCalendarDays(month) }
    // Un seul mesureur de texte pour toute la grille : les codes se répètent d'une case à l'autre.
    val textMeasurer = rememberTextMeasurer(cacheSize = 32)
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
                        calendars = calendars,
                        bandStyles = bandStyles,
                        data = months[YearMonth.from(day.date)],
                        isToday = day.date == today,
                        isSelected = day.date in selected,
                        textMeasurer = textMeasurer,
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
    calendars: List<AppCalendar>,
    bandStyles: Map<String, BandStyle>,
    data: MonthData?,
    isToday: Boolean,
    isSelected: Boolean,
    textMeasurer: TextMeasurer,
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
        val overflow = calendars.size > MAX_BANDS
        val shown = if (overflow) calendars.take(MAX_BANDS - 1) else calendars
        val bands = shown.map { calendar ->
            data?.event(calendar.googleCalendarId, day.date)?.let { bandStyles[it.typeId] ?: UNKNOWN_TYPE }
        }
        val more = if (overflow) calendars.drop(MAX_BANDS - 1).count { data?.event(it.googleCalendarId, day.date) != null } else null
        Bands(bands, more, textMeasurer, LocalContentColor.current, Modifier.fillMaxWidth().weight(2f))
    }
}

/**
 * Bandes d'une case dessinées en une passe : une ligne par calendrier (vide si aucune saisie),
 * puis « +n » s'il y a plus de calendriers que de lignes. Le code du type n'est écrit que si la
 * hauteur de la ligne le permet.
 *
 * Remplace une `BoxWithConstraints` par bande : jusqu'à 168 sous-compositions par mois.
 */
@Composable
private fun Bands(
    bands: List<BandStyle?>,
    /** Saisies des calendriers non affichés ; `null` si tous les calendriers ont leur ligne. */
    more: Int?,
    textMeasurer: TextMeasurer,
    moreColor: Color,
    modifier: Modifier
) {
    val rows = bands.size + if (more != null) 1 else 0
    val description = (bands.mapNotNull { it?.code } + listOfNotNull(more?.takeIf { it > 0 }?.let { "+$it" }))
        .joinToString(" ")
    Spacer(
        modifier
            .semantics { if (description.isNotEmpty()) contentDescription = description }
            .drawWithCache {
                if (rows == 0 || size.width <= 0f || size.height <= 0f) return@drawWithCache onDrawBehind { }
                val rowHeight = size.height / rows
                val maxWidth = Constraints(maxWidth = size.width.toInt())
                val fitting = (rowHeight * 0.8f).toSp()
                val codeSize = if (fitting.value > 12f) 12.sp else fitting
                val codes: List<TextLayoutResult?> = bands.map { band ->
                    if (band == null || fitting.value < 6f) null
                    else textMeasurer.measure(
                        band.code,
                        TextStyle(
                            color = band.contentColor, fontSize = codeSize, lineHeight = codeSize, fontWeight = FontWeight.Bold,
                            platformStyle = PlatformTextStyle(includeFontPadding = false)
                        ),
                        overflow = TextOverflow.Clip, softWrap = false, maxLines = 1, constraints = maxWidth
                    )
                }
                val moreText = more?.takeIf { it > 0 }?.let {
                    textMeasurer.measure(
                        "+$it", TextStyle(color = moreColor, fontSize = 9.sp, lineHeight = 9.sp),
                        overflow = TextOverflow.Clip, softWrap = false, maxLines = 1, constraints = maxWidth
                    )
                }
                onDrawBehind {
                    fun centered(layout: TextLayoutResult, row: Int) = drawText(
                        layout,
                        topLeft = Offset(
                            (size.width - layout.size.width) / 2f,
                            row * rowHeight + (rowHeight - layout.size.height) / 2f
                        )
                    )
                    bands.forEachIndexed { row, band ->
                        if (band != null) {
                            drawRect(band.color, Offset(0f, row * rowHeight), Size(size.width, rowHeight))
                            codes[row]?.let { centered(it, row) }
                        }
                    }
                    moreText?.let { centered(it, bands.size) }
                }
            }
    )
}
