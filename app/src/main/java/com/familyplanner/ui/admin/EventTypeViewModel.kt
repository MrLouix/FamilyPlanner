package com.familyplanner.ui.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.familyplanner.data.google.ApiResult
import com.familyplanner.data.model.AppConfig
import com.familyplanner.data.model.BatchProgress
import com.familyplanner.data.model.EventType
import com.familyplanner.data.repository.BatchOperationsRepository
import com.familyplanner.data.repository.ConfigRepository
import com.familyplanner.data.repository.GoogleCalendarRepository
import com.familyplanner.data.session.SessionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject

data class EventTypeUiState(
    val busyMessage: String? = null,
    val error: String? = null,
    val info: String? = null,
    val retitle: BatchProgress.Running? = null,
    /** typeId → libellé dont la propagation a partiellement échoué : action « Réessayer ». */
    val pendingRetitles: Map<String, String> = emptyMap()
)

/** Types de journée : création, renommage par lot, archivage, suppression si inutilisé (§9.5). */
@HiltViewModel
class EventTypeViewModel @Inject constructor(
    private val session: SessionManager,
    private val configRepository: ConfigRepository,
    private val calendars: GoogleCalendarRepository,
    private val batch: BatchOperationsRepository
) : ViewModel() {

    val config: StateFlow<AppConfig?> = session.config

    private val _state = MutableStateFlow(EventTypeUiState())
    val state: StateFlow<EventTypeUiState> = _state.asStateFlow()

    fun dismissMessages() = _state.update { it.copy(error = null, info = null) }

    private fun save(message: String, type: EventType, after: suspend () -> Unit = {}) = viewModelScope.launch {
        val config = config.value ?: return@launch
        _state.update { it.copy(busyMessage = message, error = null, info = null) }
        val result = configRepository.saveEventType(config.configCalendarId, type)
        if (result is ApiResult.Ok) {
            session.reload()
            after()
        }
        _state.update { it.copy(busyMessage = null, error = result.errorOrNull()?.userMessage ?: it.error) }
    }

    /** [calendarId] `null` : type générique ; sinon type propre à ce calendrier, coloré par [shade]. */
    fun create(label: String, code: String, calendarId: String?, color: String, shade: Int?) = save(
        "Création du type…",
        EventType(UUID.randomUUID().toString(), label, color, active = true, code = code, calendarId = calendarId, shade = shade)
    )

    /**
     * Renommer met à jour, par lot, le titre Google des saisies de ce type à partir
     * d'aujourd'hui. Les saisies passées gardent l'ancien titre (§9.5).
     */
    fun update(type: EventType, label: String, code: String, color: String, shade: Int?) {
        val renamed = label != type.label
        save("Enregistrement…", type.copy(label = label, code = code, color = color, shade = shade)) {
            if (renamed) retitle(type.typeId, label)
        }
    }

    fun retryRetitle(typeId: String) {
        val label = _state.value.pendingRetitles[typeId] ?: return
        viewModelScope.launch { retitle(typeId, label) }
    }

    private suspend fun retitle(typeId: String, label: String) {
        val config = config.value ?: return
        val ids = calendarsOf(config, typeId)
        batch.retitleFrom(typeId, label, LocalDate.now(), ids).collect { progress ->
            when (progress) {
                is BatchProgress.Running -> _state.update { it.copy(retitle = progress) }
                is BatchProgress.Done -> _state.update {
                    if (progress.failed.isEmpty()) {
                        it.copy(retitle = null, pendingRetitles = it.pendingRetitles - typeId,
                            info = if (progress.succeeded > 0) "${progress.succeeded} saisie(s) renommée(s) dans Google Agenda." else null)
                    } else {
                        it.copy(retitle = null, pendingRetitles = it.pendingRetitles + (typeId to label),
                            error = "${progress.failed.size} saisie(s) non renommée(s) dans Google Agenda. Utilisez « Réessayer ».")
                    }
                }
            }
        }
    }

    /** Calendriers où un type peut être saisi : tous pour un type générique, sinon le sien. */
    private fun calendarsOf(config: AppConfig, typeId: String): List<String> {
        val type = config.typeById(typeId)
        return config.calendars.map { it.googleCalendarId }.filter { type == null || type.appliesTo(it) }
    }

    /** Archiver (action par défaut) : le type n'est plus proposé, les saisies restent affichées. */
    fun setActive(type: EventType, active: Boolean) =
        save(if (active) "Réactivation…" else "Archivage…", type.copy(active = active))

    /** Suppression définitive, seulement si le type n'est utilisé nulle part. */
    fun delete(type: EventType) = viewModelScope.launch {
        val config = config.value ?: return@launch
        _state.update { it.copy(busyMessage = "Recherche des saisies de ce type…", error = null, info = null) }
        val count = calendars.countEventsByType(calendarsOf(config, type.typeId), type.typeId)
        val error = when {
            count is ApiResult.Err -> count.error.userMessage
            (count as ApiResult.Ok).value > 0 -> "Utilisé par ${count.value} jour(s), archivez-le plutôt."
            else -> configRepository.deleteEventType(config.configCalendarId, type.typeId).errorOrNull()?.userMessage
        }
        if (error == null) session.reload()
        _state.update { it.copy(busyMessage = null, error = error, info = if (error == null) "Type supprimé." else null) }
    }
}
