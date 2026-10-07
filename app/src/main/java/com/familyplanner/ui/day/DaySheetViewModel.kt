package com.familyplanner.ui.day

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.familyplanner.data.google.ApiResult
import com.familyplanner.data.google.ErrorKind
import com.familyplanner.data.google.EventMapper
import com.familyplanner.data.model.AppEvent
import com.familyplanner.data.planning.PlanningStore
import com.familyplanner.data.repository.GoogleCalendarRepository
import com.familyplanner.data.repository.SaveOutcome
import com.familyplanner.data.session.AuthState
import com.familyplanner.data.session.SessionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

/** Ligne en cours d'édition. */
data class DayEdit(
    val googleCalendarId: String,
    val typeId: String?,
    val note: String,
    val original: AppEvent?
) {
    val isDirty: Boolean get() = typeId != original?.typeId || note != original?.note.orEmpty()
}

/** Conflit à trancher (§12.3). */
data class DayConflict(val edit: DayEdit, val current: AppEvent)

/** Dernier jour effacé, pour le snackbar « Annuler » (§9.2). */
data class ClearedDay(val event: AppEvent, val label: String)

data class DaySheetState(
    val date: LocalDate? = null,
    val edit: DayEdit? = null,
    val savingCalendarId: String? = null,
    val conflict: DayConflict? = null,
    val message: String? = null
)

/** Feuille du jour : lecture, édition, conflits, effacement avec annulation (§9.2). */
@HiltViewModel
class DaySheetViewModel @Inject constructor(
    private val session: SessionManager,
    private val store: PlanningStore,
    private val calendars: GoogleCalendarRepository
) : ViewModel() {

    private val _state = MutableStateFlow(DaySheetState())
    val state: StateFlow<DaySheetState> = _state.asStateFlow()

    private val _cleared = MutableStateFlow<ClearedDay?>(null)
    val cleared: StateFlow<ClearedDay?> = _cleared.asStateFlow()

    fun open(date: LocalDate) {
        _state.value = DaySheetState(date = date)
    }

    fun close() {
        _state.value = DaySheetState()
    }

    fun startEdit(googleCalendarId: String) {
        val date = _state.value.date ?: return
        val existing = store.get(date)?.event(googleCalendarId, date)
        val config = session.config.value
        // Un type archivé reste sélectionné s'il est déjà saisi, mais n'est plus proposé.
        val typeId = existing?.typeId?.takeIf { config?.typeById(it) != null }
        _state.update { it.copy(edit = DayEdit(googleCalendarId, typeId, existing?.note.orEmpty(), existing), message = null) }
    }

    fun cancelEdit() = _state.update { it.copy(edit = null) }

    fun selectType(typeId: String) = _state.update { s -> s.copy(edit = s.edit?.copy(typeId = typeId)) }

    fun setNote(note: String) = _state.update { s -> s.copy(edit = s.edit?.copy(note = note.take(EventMapper.NOTE_MAX_LENGTH))) }

    fun dismissMessage() = _state.update { it.copy(message = null) }

    fun save() {
        val edit = _state.value.edit ?: return
        persist(edit, existing = edit.original)
    }

    /** « Remplacer par mon choix » : nouvel enregistrement avec l'etag à jour. */
    fun resolveConflictReplace() {
        val conflict = _state.value.conflict ?: return
        _state.update { it.copy(conflict = null) }
        persist(conflict.edit.copy(original = conflict.current), existing = conflict.current)
    }

    /** « Garder » : on affiche la saisie de l'autre membre. */
    fun resolveConflictKeep() {
        val conflict = _state.value.conflict ?: return
        store.updateDay(conflict.current.googleCalendarId, conflict.current.date, conflict.current)
        _state.update { it.copy(conflict = null, edit = null) }
    }

    private fun persist(edit: DayEdit, existing: AppEvent?) {
        val date = _state.value.date ?: return
        val typeId = edit.typeId ?: return
        val config = session.config.value ?: return
        val user = session.session?.user ?: return
        val label = config.typeById(typeId)?.label ?: return
        _state.update { it.copy(savingCalendarId = edit.googleCalendarId, message = null) }
        viewModelScope.launch {
            val result = calendars.saveDay(edit.googleCalendarId, date, typeId, label, edit.note, user.userId, existing)
            _state.update { it.copy(savingCalendarId = null) }
            when (result) {
                is ApiResult.Ok -> when (val outcome = result.value) {
                    is SaveOutcome.Saved -> {
                        store.updateDay(edit.googleCalendarId, date, outcome.event)
                        _state.update { it.copy(edit = null) }
                    }
                    is SaveOutcome.Conflict -> {
                        store.updateDay(edit.googleCalendarId, date, outcome.current)
                        _state.update { it.copy(conflict = DayConflict(edit, outcome.current)) }
                    }
                }
                is ApiResult.Err -> handleError(result.error.kind, result.error.userMessage, edit.googleCalendarId, date)
            }
        }
    }

    /** Effacement sans confirmation ; le snackbar permet d'annuler (§9.2). */
    fun clearDay() {
        val edit = _state.value.edit ?: return
        val event = edit.original ?: return
        val date = event.date
        val label = session.config.value?.typeById(event.typeId)?.label ?: "Type inconnu"
        _state.update { it.copy(savingCalendarId = event.googleCalendarId, message = null) }
        viewModelScope.launch {
            val result = calendars.deleteDay(event)
            _state.update { it.copy(savingCalendarId = null) }
            when (result) {
                is ApiResult.Ok -> {
                    store.updateDay(event.googleCalendarId, date, null)
                    _state.update { it.copy(edit = null) }
                    _cleared.value = ClearedDay(event, label)
                }
                is ApiResult.Err -> handleError(result.error.kind, result.error.userMessage, event.googleCalendarId, date)
            }
        }
    }

    /** Annulation de l'effacement : réenregistrement des valeurs (restauration, §4.2 étape 3a). */
    fun undoClear() {
        val cleared = _cleared.value ?: return
        _cleared.value = null
        val event = cleared.event
        val user = session.session?.user ?: return
        val label = session.config.value?.typeById(event.typeId)?.label ?: cleared.label
        viewModelScope.launch {
            val result = calendars.saveDay(event.googleCalendarId, event.date, event.typeId, label, event.note, user.userId, existing = null)
            when (val outcome = result.getOrNull()) {
                is SaveOutcome.Saved -> store.updateDay(event.googleCalendarId, event.date, outcome.event)
                is SaveOutcome.Conflict -> store.updateDay(event.googleCalendarId, event.date, outcome.current)
                null -> _state.update { it.copy(message = "Annulation impossible : ${result.errorOrNull()?.userMessage}") }
            }
        }
    }

    fun consumeCleared() {
        _cleared.value = null
    }

    private suspend fun handleError(kind: ErrorKind, message: String, googleCalendarId: String, date: LocalDate) {
        when (kind) {
            ErrorKind.FORBIDDEN -> {
                // Droit retiré entre-temps : on recharge les droits (§6.2).
                _state.update { it.copy(edit = null, message = "Vos droits sur ce calendrier ont changé.") }
                session.reload()
            }
            ErrorKind.NOT_FOUND, ErrorKind.PRECONDITION_FAILED, ErrorKind.CONFLICT -> {
                store.reloadDay(googleCalendarId, date)
                _state.update { it.copy(edit = null, message = "Ce jour a été modifié entre-temps. Vérifiez puis recommencez.") }
            }
            else -> _state.update { it.copy(message = message) }
        }
    }

    /** Écriture possible : droit éditeur et connexion (§11 : hors ligne = lecture seule). */
    fun canWrite(googleCalendarId: String): Boolean {
        val ready = session.state.value as? AuthState.Ready ?: return false
        return !ready.offline && ready.session.canWrite(googleCalendarId)
    }
}
