package com.familyplanner.ui.event

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.model.AppEvent
import com.familyplanner.data.model.EventType
import com.familyplanner.data.repository.ConfigRepository
import com.familyplanner.data.repository.GoogleCalendarRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

// ---------------------------------------------------------------------------
// Mode d'édition — création vs modification
// ---------------------------------------------------------------------------

/**
 * Mode d'utilisation du ViewModel/Sheet.
 *
 * - [Create] : création d'un nouvel événement pour une date donnée.
 * - [Edit]   : modification d'un événement existant.
 */
sealed class EventEditMode {
    /** Création d'un événement sur [targetDate]. */
    data class Create(val targetDate: LocalDate) : EventEditMode()

    /** Modification de [existingEvent]. */
    data class Edit(val existingEvent: AppEvent) : EventEditMode()
}

// ---------------------------------------------------------------------------
// UiState — état du formulaire et des opérations asynchrones
// ---------------------------------------------------------------------------

sealed class EventEditUiState {
    /** Chargement initial de la config (listes de calendriers, types). */
    object LoadingConfig : EventEditUiState()

    /** Formulaire prêt à être rempli. */
    object Ready : EventEditUiState()

    /** Enregistrement en cours (création ou modification). */
    object Saving : EventEditUiState()

    /**
     * Opération terminée avec succès.
     * Signal pour fermer le sheet et rafraîchir le calendrier.
     *
     * @param createdOrUpdatedEvent  L'événement créé ou modifié.
     */
    data class Success(val createdOrUpdatedEvent: AppEvent) : EventEditUiState()

    /** Une erreur est survenue. */
    data class Error(val message: String) : EventEditUiState()
}

// ---------------------------------------------------------------------------
// EventEditViewModel
// ---------------------------------------------------------------------------

/**
 * ViewModel du formulaire de création / modification d'un événement (EventEditBottomSheet).
 *
 * Responsabilités :
 * - Charger la configuration (calendriers applicatifs, types de journée actifs) depuis
 *   [ConfigRepository] pour alimenter les listes du formulaire.
 * - Pré-remplir le formulaire en mode [EventEditMode.Edit] (calendrier, type, note existants).
 * - Valider le formulaire avant soumission.
 * - Créer l'événement via [GoogleCalendarRepository.createEvent] (mode Create) :
 *   stocke les données dans `extendedProperties.private` avec les clés
 *   `app`, `calendarId`, `typeId`, `createdBy`, `note`.
 * - Mettre à jour l'événement via [GoogleCalendarRepository.updateEvent] (mode Edit) :
 *   met à jour `extendedProperties.private.typeId` et/ou `extendedProperties.private.note`
 *   + `description`.
 *
 * Usage depuis le composable :
 * ```kotlin
 * LaunchedEffect(mode) {
 *     viewModel.initializeFor(mode, currentUserId)
 * }
 * ```
 *
 * @param calendarRepository  Repository Google Calendar (appels API REST).
 * @param configRepository    Repository de configuration (calendriers, types).
 */
@HiltViewModel
class EventEditViewModel @Inject constructor(
    private val calendarRepository: GoogleCalendarRepository,
    private val configRepository: ConfigRepository
) : ViewModel() {

    // -----------------------------------------------------------------------
    // État interne mutable
    // -----------------------------------------------------------------------

    private val _uiState = MutableStateFlow<EventEditUiState>(EventEditUiState.LoadingConfig)
    private val _availableCalendars = MutableStateFlow<List<AppCalendar>>(emptyList())
    private val _availableEventTypes = MutableStateFlow<List<EventType>>(emptyList())

    // Formulaire
    private val _selectedCalendar = MutableStateFlow<AppCalendar?>(null)
    private val _selectedEventType = MutableStateFlow<EventType?>(null)
    private val _noteText = MutableStateFlow("")
    private val _targetDate = MutableStateFlow<LocalDate?>(null)

    // Mode courant et userId de l'auteur
    private var currentMode: EventEditMode? = null
    private var currentUserId: String = ""

    // -----------------------------------------------------------------------
    // Interface publique — StateFlows exposés à la UI
    // -----------------------------------------------------------------------

    /** État global du formulaire (LoadingConfig, Ready, Saving, Success, Error). */
    val uiState: StateFlow<EventEditUiState> = _uiState.asStateFlow()

    /** Liste des calendriers disponibles pour le sélecteur. */
    val availableCalendars: StateFlow<List<AppCalendar>> = _availableCalendars.asStateFlow()

    /** Liste des types de journée actifs pour le sélecteur. */
    val availableEventTypes: StateFlow<List<EventType>> = _availableEventTypes.asStateFlow()

    /** Calendrier actuellement sélectionné dans le formulaire. */
    val selectedCalendar: StateFlow<AppCalendar?> = _selectedCalendar.asStateFlow()

    /** Type de journée actuellement sélectionné dans le formulaire. */
    val selectedEventType: StateFlow<EventType?> = _selectedEventType.asStateFlow()

    /** Texte courant du champ note. */
    val noteText: StateFlow<String> = _noteText.asStateFlow()

    /** Date cible de l'événement (lecture seule, non modifiable dans le formulaire). */
    val targetDate: StateFlow<LocalDate?> = _targetDate.asStateFlow()

    // -----------------------------------------------------------------------
    // Initialisation
    // -----------------------------------------------------------------------

    /**
     * Initialise le ViewModel pour le mode et l'utilisateur donnés.
     *
     * - Charge la configuration depuis [ConfigRepository].
     * - En mode [EventEditMode.Create] : initialise la date et pré-sélectionne
     *   le premier calendrier disponible (si un seul existe).
     * - En mode [EventEditMode.Edit] : pré-remplit le formulaire avec les données
     *   de l'événement existant (calendrier, type, note).
     *
     * @param mode          Mode de fonctionnement (Create ou Edit).
     * @param loggedUserId  UUID de l'utilisateur connecté (stocké dans createdBy pour la création).
     */
    fun initializeFor(mode: EventEditMode, loggedUserId: String) {
        currentMode = mode
        currentUserId = loggedUserId
        _uiState.value = EventEditUiState.LoadingConfig

        viewModelScope.launch {
            try {
                val config = configRepository.loadConfig()

                // Remplissage des listes du formulaire
                _availableCalendars.value = config.calendars
                _availableEventTypes.value = config.eventTypes.filter { it.active }

                when (mode) {
                    is EventEditMode.Create -> {
                        // Date cible fixée à la création
                        _targetDate.value = mode.targetDate
                        // Pré-sélection automatique si un seul calendrier
                        if (config.calendars.size == 1) {
                            _selectedCalendar.value = config.calendars.first()
                        }
                        // Réinitialisation du formulaire
                        _selectedEventType.value = null
                        _noteText.value = ""
                    }

                    is EventEditMode.Edit -> {
                        val existingEvent = mode.existingEvent
                        _targetDate.value = existingEvent.date

                        // Pré-remplissage du calendrier
                        _selectedCalendar.value =
                            config.calendars.find { it.calendarId == existingEvent.calendarId }

                        // Pré-remplissage du type de journée
                        _selectedEventType.value =
                            config.eventTypes.find { it.typeId == existingEvent.typeId }

                        // Pré-remplissage de la note
                        _noteText.value = existingEvent.note
                    }
                }

                _uiState.value = EventEditUiState.Ready

            } catch (e: Exception) {
                _uiState.value = EventEditUiState.Error(
                    "Impossible de charger la configuration : ${e.message}"
                )
            }
        }
    }

    // -----------------------------------------------------------------------
    // Mise à jour des champs du formulaire
    // -----------------------------------------------------------------------

    /**
     * Sélectionne un calendrier dans le formulaire.
     *
     * @param calendar  Le calendrier sélectionné (depuis la liste déroulante ou les chips).
     */
    fun selectCalendar(calendar: AppCalendar) {
        _selectedCalendar.value = calendar
    }

    /**
     * Sélectionne un type de journée dans le formulaire.
     *
     * @param eventType  Le type de journée sélectionné.
     */
    fun selectEventType(eventType: EventType) {
        _selectedEventType.value = eventType
    }

    /**
     * Met à jour le texte de la note (appelé à chaque frappe).
     *
     * @param text  Nouveau texte de la note.
     */
    fun onNoteChanged(text: String) {
        _noteText.value = text
    }

    // -----------------------------------------------------------------------
    // Soumission du formulaire
    // -----------------------------------------------------------------------

    /**
     * Soumet le formulaire (création ou modification selon le mode).
     *
     * Validations pré-soumission :
     * - Un calendrier doit être sélectionné.
     * - Un type de journée doit être sélectionné.
     *
     * **Mode Create** → appel [GoogleCalendarRepository.createEvent] :
     * - Stocke `app=familyplanner`, `calendarId`, `typeId`, `createdBy`, `note`
     *   dans `extendedProperties.private`.
     * - Copie la note dans `description` (lisibilité Google Calendar natif).
     *
     * **Mode Edit** → appel [GoogleCalendarRepository.updateEvent] :
     * - Met à jour `typeId` si modifié (+ summary Google = nouveau label).
     * - Met à jour `note` si modifiée (+ description Google).
     *
     * En cas de succès, l'état passe à [EventEditUiState.Success] avec l'événement
     * créé/modifié — signal pour le composable de fermer le sheet et rafraîchir.
     */
    fun submitForm() {
        val calendar = _selectedCalendar.value
        val eventType = _selectedEventType.value
        val date = _targetDate.value
        val note = _noteText.value.trim()

        // Validation
        if (calendar == null) {
            _uiState.value = EventEditUiState.Error("Veuillez sélectionner un calendrier")
            return
        }
        if (eventType == null) {
            _uiState.value = EventEditUiState.Error("Veuillez sélectionner un type de journée")
            return
        }

        _uiState.value = EventEditUiState.Saving

        viewModelScope.launch {
            try {
                val resultEvent: AppEvent = when (val mode = currentMode) {

                    // -----------------------------------------------------------
                    // Création d'un événement
                    // -----------------------------------------------------------
                    is EventEditMode.Create -> {
                        requireNotNull(date) { "La date ne peut pas être nulle en mode Create" }

                        // createEvent stocke dans extendedProperties.private :
                        // { app, calendarId, typeId, createdBy, note }
                        // et copie la note dans description
                        calendarRepository.createEvent(
                            googleCalendarId = calendar.googleCalendarId,
                            date             = date,
                            typeId           = eventType.typeId,
                            calendarId       = calendar.calendarId,
                            userId           = currentUserId,
                            note             = note
                        )
                    }

                    // -----------------------------------------------------------
                    // Modification d'un événement existant
                    // -----------------------------------------------------------
                    is EventEditMode.Edit -> {
                        val existingEvent = mode.existingEvent

                        // Détermine ce qui a changé (pour ne patcher que le nécessaire)
                        val typeChanged = existingEvent.typeId != eventType.typeId
                        val noteChanged = existingEvent.note != note

                        // updateEvent met à jour extendedProperties.private.typeId et/ou note
                        // + summary Google (=label du type) et description
                        calendarRepository.updateEvent(
                            googleEventId    = existingEvent.googleEventId,
                            googleCalendarId = calendar.googleCalendarId,
                            newTypeId        = if (typeChanged) eventType.typeId else null,
                            newNote          = if (noteChanged) note else null
                        )

                        // Retour de l'AppEvent mis à jour (state local)
                        existingEvent.copy(
                            typeId = eventType.typeId,
                            note   = note
                        )
                    }

                    null -> throw IllegalStateException("Mode non initialisé — appeler initializeFor() avant submitForm()")
                }

                _uiState.value = EventEditUiState.Success(resultEvent)

            } catch (e: Exception) {
                _uiState.value = EventEditUiState.Error(
                    "Erreur lors de l'enregistrement : ${e.message ?: "Erreur inconnue"}"
                )
            }
        }
    }

    // -----------------------------------------------------------------------
    // Réinitialisation
    // -----------------------------------------------------------------------

    /**
     * Remet l'état à [EventEditUiState.Ready] (après consommation d'un état Error par la UI).
     */
    fun resetError() {
        if (_uiState.value is EventEditUiState.Error) {
            _uiState.value = EventEditUiState.Ready
        }
    }
}
