package com.familyplanner.data.repository

import com.familyplanner.data.google.ApiResult
import com.familyplanner.data.google.ErrorKind
import com.familyplanner.data.model.AppEvent
import com.familyplanner.data.model.BatchAction
import com.familyplanner.data.model.BatchFailure
import com.familyplanner.data.model.BatchPlan
import com.familyplanner.data.model.BatchProgress
import com.familyplanner.data.model.ConflictStrategy
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** Jour modifié pendant un lot, pour mettre l'affichage à jour au fil de l'eau. */
typealias DayUpdate = (googleCalendarId: String, date: LocalDate, event: AppEvent?) -> Unit

/**
 * Opérations par lot (§9.3, §9.5) : une requête individuelle par jour, au plus 4 en parallèle,
 * chacune avec l'algorithme de la feuille du jour. Grâce aux ID déterministes, relancer un lot
 * interrompu ne crée jamais de doublon. Annuler la collecte du flux arrête le lot ; ce qui est
 * fait reste fait.
 */
@Singleton
class BatchOperationsRepository @Inject constructor(
    private val calendars: GoogleCalendarRepository
) {

    fun execute(plan: BatchPlan, typeLabel: String?, userId: String, onDay: DayUpdate = { _, _, _ -> }): Flow<BatchProgress> {
        val tasks: List<Pair<LocalDate, suspend () -> String?>> = buildList {
            val action = plan.action
            if (action is BatchAction.ApplyType) {
                val label = typeLabel.orEmpty()
                plan.toCreate.forEach { date -> add(date to { apply(plan.googleCalendarId, date, action, label, userId, null, onDay) }) }
                plan.toReplace.forEach { event -> add(event.date to { apply(plan.googleCalendarId, event.date, action, label, userId, event, onDay) }) }
            }
            plan.toDelete.forEach { event -> add(event.date to { clear(event, onDay) }) }
        }
        return run(tasks)
    }

    /** Renommage d'un type : titre Google des saisies à partir de [from] (§9.5). */
    fun retitleFrom(typeId: String, newLabel: String, from: LocalDate, googleCalendarIds: List<String>): Flow<BatchProgress> =
        channelFlow {
            val events = mutableListOf<AppEvent>()
            for (id in googleCalendarIds) {
                when (val found = calendars.findEventsByType(id, typeId, from)) {
                    is ApiResult.Ok -> events += found.value
                    is ApiResult.Err -> if (found.error.kind != ErrorKind.NOT_FOUND) {
                        send(BatchProgress.Done(0, listOf(BatchFailure(from, found.error.userMessage))))
                        return@channelFlow
                    }
                }
            }
            val tasks = events.map { event ->
                event.date to suspend { calendars.retitleDay(event, newLabel).errorOrNull()?.userMessage }
            }
            runInto(this, tasks)
        }

    private fun run(tasks: List<Pair<LocalDate, suspend () -> String?>>): Flow<BatchProgress> =
        channelFlow { runInto(this, tasks) }

    private suspend fun runInto(scope: ProducerScope<BatchProgress>, tasks: List<Pair<LocalDate, suspend () -> String?>>) {
        val semaphore = Semaphore(PARALLELISM)
        val lock = Mutex()
        var processed = 0
        val failures = mutableListOf<BatchFailure>()
        scope.send(BatchProgress.Running(0, tasks.size))
        val jobs = tasks.map { (date, task) ->
            scope.launch {
                val error = semaphore.withPermit { task() }
                lock.withLock {
                    processed++
                    if (error != null) failures += BatchFailure(date, error)
                    scope.send(BatchProgress.Running(processed, tasks.size))
                }
            }
        }
        jobs.forEach { it.join() }
        scope.send(BatchProgress.Done(tasks.size - failures.size, failures.sortedBy { it.date }))
    }

    /** Renvoie le message d'erreur, ou `null` si le jour est traité. */
    private suspend fun apply(
        calendarId: String, date: LocalDate, action: BatchAction.ApplyType, label: String,
        userId: String, existing: AppEvent?, onDay: DayUpdate
    ): String? {
        // En cas de remplacement, la note existante est conservée (§9.3).
        var current = existing
        repeat(2) {
            val result = calendars.saveDay(calendarId, date, action.typeId, label, current?.note.orEmpty(), userId, current)
            when (val outcome = result.getOrNull()) {
                is SaveOutcome.Saved -> {
                    onDay(calendarId, date, outcome.event)
                    return null
                }
                is SaveOutcome.Conflict -> {
                    onDay(calendarId, date, outcome.current)
                    // Pas de dialogue en multi-sélection : la stratégie choisie s'applique (§12.3).
                    if (action.conflict == ConflictStrategy.SKIP || outcome.current.typeId == action.typeId) return null
                    current = outcome.current
                }
                null -> return result.errorOrNull()?.userMessage
            }
        }
        return "Modifié en même temps par un autre membre"
    }

    private suspend fun clear(event: AppEvent, onDay: DayUpdate): String? {
        val result = calendars.deleteDay(event)
        if (result is ApiResult.Ok) {
            onDay(event.googleCalendarId, event.date, null)
            return null
        }
        // Saisie modifiée entre-temps : on relit et on efface la version à jour.
        if (result.errorOrNull()?.kind == ErrorKind.PRECONDITION_FAILED) {
            val current = calendars.getDay(event.googleCalendarId, event.date).getOrNull()
                ?: return null.also { onDay(event.googleCalendarId, event.date, null) }
            val retried = calendars.deleteDay(current)
            if (retried is ApiResult.Ok) {
                onDay(event.googleCalendarId, event.date, null)
                return null
            }
            return retried.errorOrNull()?.userMessage
        }
        return result.errorOrNull()?.userMessage
    }

    companion object {
        const val PARALLELISM = 4
    }
}
