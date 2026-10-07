package com.familyplanner.data.planning

import com.familyplanner.data.model.AppEvent
import com.familyplanner.data.model.BatchAction
import com.familyplanner.data.model.BatchPlan
import com.familyplanner.data.model.ConflictStrategy
import java.time.DayOfWeek
import java.time.LocalDate

/** Motif d'un jour ignoré, pour l'aperçu (« 4 ignorés (week-ends) »). */
enum class SkipReason(val label: String) {
    WEEKEND("week-ends"),
    HOLIDAY("fériés et congés"),
    KEPT("déjà saisis, conservés"),
    UNCHANGED("déjà de ce type"),
    EMPTY("déjà vides")
}

/** Plan et motifs des jours ignorés. */
data class PlannedBatch(val plan: BatchPlan, val skipReasons: Map<LocalDate, SkipReason>) {

    /** « 15 jours sélectionnés : 9 créés, 2 remplacés, 4 ignorés (week-ends) » (§9.3). */
    fun summary(): String {
        val total = plan.toCreate.size + plan.toReplace.size + plan.toDelete.size + plan.skipped.size
        val parts = buildList {
            if (plan.toCreate.isNotEmpty()) add("${plan.toCreate.size} créé(s)")
            if (plan.toReplace.isNotEmpty()) add("${plan.toReplace.size} remplacé(s)")
            if (plan.toDelete.isNotEmpty()) add("${plan.toDelete.size} effacé(s)")
            if (plan.skipped.isNotEmpty()) {
                val reasons = skipReasons.values.groupingBy { it }.eachCount()
                    .entries.sortedBy { it.key.ordinal }.joinToString(", ") { "${it.value} ${it.key.label}" }
                add("${plan.skipped.size} ignoré(s) ($reasons)")
            }
        }
        return "$total jour(s) sélectionné(s) : " + parts.joinToString(", ")
    }
}

/**
 * Calcul du plan d'une multi-sélection AVANT exécution (§9.3). Fonction pure : elle ne voit que
 * les données déjà chargées, passées en paramètre.
 */
object MultiDayPlanner {

    fun plan(
        dates: Collection<LocalDate>,
        googleCalendarId: String,
        action: BatchAction,
        skipWeekends: Boolean,
        skipHolidays: Boolean,
        isHoliday: (LocalDate) -> Boolean,
        existing: (LocalDate) -> AppEvent?
    ): PlannedBatch {
        val toCreate = mutableListOf<LocalDate>()
        val toReplace = mutableListOf<AppEvent>()
        val toDelete = mutableListOf<AppEvent>()
        val skipReasons = linkedMapOf<LocalDate, SkipReason>()

        for (date in dates.toSortedSet()) {
            if (skipWeekends && (date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY)) {
                skipReasons[date] = SkipReason.WEEKEND
                continue
            }
            if (skipHolidays && isHoliday(date)) {
                skipReasons[date] = SkipReason.HOLIDAY
                continue
            }
            val current = existing(date)
            when (action) {
                is BatchAction.ApplyType -> when {
                    current == null -> toCreate += date
                    current.typeId == action.typeId && !current.hasDuplicates -> skipReasons[date] = SkipReason.UNCHANGED
                    action.conflict == ConflictStrategy.REPLACE -> toReplace += current
                    else -> skipReasons[date] = SkipReason.KEPT
                }
                BatchAction.Clear ->
                    if (current != null) toDelete += current else skipReasons[date] = SkipReason.EMPTY
            }
        }
        return PlannedBatch(
            BatchPlan(googleCalendarId, action, toCreate, toReplace, toDelete, skipReasons.keys.toList()),
            skipReasons
        )
    }
}
