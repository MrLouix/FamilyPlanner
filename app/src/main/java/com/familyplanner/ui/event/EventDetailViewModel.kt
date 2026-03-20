package com.familyplanner.ui.event

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.model.AppEvent
import com.familyplanner.data.model.AppUser
import com.familyplanner.data.model.EventType
import com.familyplanner.data.repository.ConfigRepository
import com.familyplanner.data.repository.GoogleCalendarRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

// ---------------------------------------------------------------------------
// UiState — sealed class pour les opérations asynchrones de la fiche détail
// ---------------------------------------------------------------------------

sealed class EventDetailUiState {
    /** Aucune opération en cours — état par défaut. */
    object Idle : EventDetailUiState()

    /** Sauvegarde de la note en cours. */
    object Saving : EventDetailUiState()

    /** Note sauvegardée avec succès. */
    object NoteSaved : EventDetailUiState()

    /** Suppression de l'événement en cours. */
    object Deleting : EventDetailUiState()

    /** Événement supprimé avec succès. Utilisé pour fermer le bottom sheet. */
    object Deleted : EventDetailUiState()

    /**
     * Une erreur est survenue.
     *
     * @param message  Message lisible à afficher dans un snackbar.
     */
    data class Error(val message: String) : EventDetailUiState()
}

// ---------------------------------------------------------------------------
// EventDetailViewModel
// ---------------------------------------------------------------------------

/**
 * ViewModel de la fiche détail d'un événement (EventDetailSheet).
 *
 * Responsabilités :
 * - Charger les données complémentaires depuis [ConfigRepository] :
 *   type de journée, calendrier, auteur de l'événement.
 * - Gérer le mode d'édition inline de la note.
 * - Sauvegarder la note via [GoogleCalendarRepository.updateEvent] :
 *   stockée dans `extendedProperties.private.note` ET dans `description`.
 * - Supprimer l'événement via [GoogleCalendarRepository.deleteEvent].
 *
 * Usage :
 * ```kotlin
 * // Depuis le composable (après avoir reçu l'AppEvent depuis MonthlyCalendarScreen)
 * LaunchedEffect(event) {
 *     viewModel.loadEvent(event)
 * }
 * ```
 *
 * @param calendarRepository  Repository Google Calendar (appels API REST).
 * @param configRepository    Repository de configuration (types, calendriers, utilisateurs).
 */
@HiltViewModel
class EventDetailViewModel @Inject constructor(
    private val calendarRepository: GoogleCalendarRepository,
    private val configRepository: ConfigRepository
) : ViewModel() {

    // -----------------------------------------------------------------------
    // État interne mutable
    // -----------------------------------------------------------------------

    private val _event = MutableStateFlow<AppEvent?>(null)
    private val _eventType = MutableStateFlow<EventType?>(null)
    private val _calendar = MutableStateFlow<AppCalendar?>(null)
    private val _createdByUser = MutableStateFlow<AppUser?>(null)
    private val _isEditingNote = MutableStateFlow(false)
    private val _noteText = MutableStateFlow("")
    private val _uiState = MutableStateFlow<EventDetailUiState>(EventDetailUiState.Idle)
    private val _showDeleteConfirmation = MutableStateFlow(false)

    /** Google Calendar ID de l'agenda contenant l'événement (nécessaire pour updateEvent/deleteEvent). */
    private var googleCalendarId: String = ""

    // -----------------------------------------------------------------------
    // Interface publique — StateFlows exposés à la UI
    // -----------------------------------------------------------------------

    /** L'événement chargé (null tant que [loadEvent] n'a pas été appelé). */
    val event: StateFlow<AppEvent?> = _event.asStateFlow()

    /** Type de journée associé à l'événement (null si non trouvé dans la config). */
    val eventType: StateFlow<EventType?> = _eventType.asStateFlow()

    /** Calendrier applicatif contenant l'événement. */
    val calendar: StateFlow<AppCalendar?> = _calendar.asStateFlow()

    /** Utilisateur qui a créé l'événement. */
    val createdByUser: StateFlow<AppUser?> = _createdByUser.asStateFlow()

    /** true si la note est actuellement en mode édition inline. */
    val isEditingNote: StateFlow<Boolean> = _isEditingNote.asStateFlow()

    /**
     * Texte courant du champ note.
     * En lecture : valeur de la note de l'événement.
     * En édition inline : valeur tapée par l'utilisateur (non encore sauvegardée).
     */
    val noteText: StateFlow<String> = _noteText.asStateFlow()

    /** État des opérations asynchrones (Saving, NoteSaved, Deleting, Deleted, Error). */
    val uiState: StateFlow<EventDetailUiState> = _uiState.asStateFlow()

    /** true si le dialog de confirmation de suppression doit être affiché. */
    val showDeleteConfirmation: StateFlow<Boolean> = _showDeleteConfirmation.asStateFlow()

    // -----------------------------------------------------------------------
    // Chargement de l'événement
    // -----------------------------------------------------------------------

    /**
     * Initialise le ViewModel avec l'événement sélectionné.
     *
     * Charge en parallèle les données complémentaires depuis [ConfigRepository] :
     * type de journée, calendrier, auteur.
     * Le googleCalendarId est résolu via la relation [AppCalendar.calendarId] → [AppCalendar.googleCalendarId].
     *
     * @param appEvent  L'événement reçu depuis MonthlyCalendarScreen (tap sur pastille).
     */
    fun loadEvent(appEvent: AppEvent) {
        // Mise à jour immédiate des données de base
        _event.value = appEvent
        _noteText.value = appEvent.note
        _isEditingNote.value = false
        _uiState.value = EventDetailUiState.Idle

        viewModelScope.launch {
            try {
                val config = configRepository.loadConfig()

                // Résolution du type de journée
                _eventType.value = config.eventTypes.find { it.typeId == appEvent.typeId }

                // Résolution du calendrier applicatif
                val appCalendar = config.calendars.find { it.calendarId == appEvent.calendarId }
                _calendar.value = appCalendar

                // Résolution du googleCalendarId pour les appels API suivants
                googleCalendarId = appCalendar?.googleCalendarId ?: ""

                // Résolution de l'auteur
                _createdByUser.value = config.users.find { it.userId == appEvent.createdBy }

            } catch (e: Exception) {
                _uiState.value = EventDetailUiState.Error(
                    "Impossible de charger les détails : ${e.message}"
                )
            }
        }
    }

    // -----------------------------------------------------------------------
    // Édition inline de la note
    // -----------------------------------------------------------------------

    /**
     * Active le mode édition inline de la note.
     * Le [noteText] conserve la valeur actuelle — l'utilisateur peut la modifier.
     */
    fun startEditingNote() {
        _noteText.value = _event.value?.note ?: ""
        _isEditingNote.value = true
        _uiState.value = EventDetailUiState.Idle
    }

    /**
     * Annule l'édition inline sans sauvegarder.
     * Restaure [noteText] à la valeur d'origine de l'événement.
     */
    fun cancelEditingNote() {
        _isEditingNote.value = false
        _noteText.value = _event.value?.note ?: ""
    }

    /**
     * Met à jour le texte de la note (appelé à chaque modification du TextField).
     *
     * @param text  Nouveau texte saisi par l'utilisateur.
     */
    fun onNoteChanged(text: String) {
        _noteText.value = text
    }

    /**
     * Sauvegarde la note via l'API Google Calendar.
     *
     * La note est stockée dans :
     * - `extendedProperties.private.note` (source de vérité applicative)
     * - `description` de l'événement Google (lisibilité dans Google Calendar natif)
     *
     * En cas de succès :
     * - L'AppEvent interne est mis à jour.
     * - Le mode édition est désactivé.
     * - L'état passe à [EventDetailUiState.NoteSaved].
     *
     * @param newNote  Nouvelle valeur de la note à persister.
     */
    fun saveNote(newNote: String) {
        val currentEvent = _event.value ?: return
        if (googleCalendarId.isEmpty()) {
            _uiState.value = EventDetailUiState.Error("Calendrier non résolu — impossible de sauvegarder")
            return
        }

        viewModelScope.launch {
            _uiState.value = EventDetailUiState.Saving
            try {
                // Appel API : met à jour extendedProperties.private.note + description
                calendarRepository.updateEvent(
                    googleEventId    = currentEvent.googleEventId,
                    googleCalendarId = googleCalendarId,
                    newNote          = newNote
                )

                // Mise à jour de l'état local
                val updatedEvent = currentEvent.copy(note = newNote)
                _event.value = updatedEvent
                _noteText.value = newNote
                _isEditingNote.value = false
                _uiState.value = EventDetailUiState.NoteSaved

            } catch (e: Exception) {
                _uiState.value = EventDetailUiState.Error(
                    "Erreur de sauvegarde : ${e.message ?: "Erreur inconnue"}"
                )
            }
        }
    }

    // -----------------------------------------------------------------------
    // Suppression de l'événement
    // -----------------------------------------------------------------------

    /** Affiche le dialog de confirmation de suppression. */
    fun requestDeleteConfirmation() {
        _showDeleteConfirmation.value = true
    }

    /** Ferme le dialog de confirmation sans supprimer. */
    fun cancelDelete() {
        _showDeleteConfirmation.value = false
    }

    /**
     * Supprime l'événement via l'API Google Calendar.
     *
     * En cas de succès, l'état passe à [EventDetailUiState.Deleted] —
     * signal pour le composable de fermer le bottom sheet et rafraîchir le calendrier.
     */
    fun deleteEvent() {
        val currentEvent = _event.value ?: return
        if (googleCalendarId.isEmpty()) {
            _uiState.value = EventDetailUiState.Error("Calendrier non résolu — impossible de supprimer")
            return
        }

        _showDeleteConfirmation.value = false

        viewModelScope.launch {
            _uiState.value = EventDetailUiState.Deleting
            try {
                calendarRepository.deleteEvent(
                    googleEventId    = currentEvent.googleEventId,
                    googleCalendarId = googleCalendarId
                )
                _uiState.value = EventDetailUiState.Deleted

            } catch (e: Exception) {
                _uiState.value = EventDetailUiState.Error(
                    "Erreur de suppression : ${e.message ?: "Erreur inconnue"}"
                )
            }
        }
    }

    // -----------------------------------------------------------------------
    // Réinitialisation
    // -----------------------------------------------------------------------

    /**
     * Remet l'état uiState à Idle (après consommation d'un état terminal par la UI).
     * À appeler depuis la UI après avoir affiché un snackbar ou fermé le sheet.
     */
    fun resetUiState() {
        _uiState.value = EventDetailUiState.Idle
    }
}
