package com.familyplanner.ui.admin

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.familyplanner.data.model.AclRole
import com.familyplanner.data.model.AclRule
import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.model.AppUser
import com.familyplanner.data.model.EventCategory
import com.familyplanner.data.model.EventType
import com.familyplanner.data.repository.ConfigRepository
import com.familyplanner.data.repository.GoogleCalendarRepository
import com.familyplanner.data.repository.CONFIG_CALENDAR_COLOR
import com.familyplanner.data.repository.CONFIG_CALENDAR_NAME
import com.familyplanner.data.repository.HOLIDAYS_CALENDAR_COLOR
import com.familyplanner.data.repository.HOLIDAYS_CALENDAR_NAME
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

// ---------------------------------------------------------------------------
// Modèles de données du wizard
// ---------------------------------------------------------------------------

/** Représente un calendrier applicatif en cours de création dans le wizard. */
data class WizardCalendar(
    val name: String,
    val color: String = "#4285F4"
)

/** Représente un type de journée en cours de création dans le wizard. */
data class WizardEventType(
    val label: String,
    val color: String = "#34A853",
    val category: EventCategory = EventCategory.WORK
)

/** Représente un utilisateur à inviter dans le wizard. */
data class WizardUser(
    val displayName: String,
    val googleEmail: String,
    val role: AclRole = AclRole.WRITER
)

// ---------------------------------------------------------------------------
// Étapes du wizard
// ---------------------------------------------------------------------------

/** Étapes numérotées du wizard de première configuration. */
enum class WizardStep {
    WELCOME,           // Étape 1 : Bienvenue
    CREATING_INFRA,    // Étape 2 : Création des agendas techniques
    CALENDARS,         // Étape 3 : Création du/des calendrier(s) applicatif(s)
    EVENT_TYPES,       // Étape 4 : Création des types de journée
    INVITE_USERS,      // Étape 5 : Invitation des autres utilisateurs
    SUMMARY            // Étape 6 : Récapitulatif
}

// ---------------------------------------------------------------------------
// SetupWizardUiState
// ---------------------------------------------------------------------------

/**
 * État UI du wizard de première configuration.
 *
 * @param currentStep           Étape actuellement affichée.
 * @param isLoading             Opération asynchrone en cours (création d'agenda, sauvegarde...).
 * @param progressMessage       Message décrivant l'opération en cours (affiché pendant isLoading).
 * @param errorMessage          Message d'erreur non bloquant (null = pas d'erreur).
 *
 * Données saisies par l'utilisateur :
 * @param adminUser             L'administrateur connecté (pré-rempli depuis AuthViewModel).
 * @param configCalendarId      ID Google de FamilyPlanner_Config (créé en étape 2).
 * @param holidaysCalendarId    ID Google de FamilyPlanner_Holidays (créé en étape 2).
 * @param infraCreated          true si les agendas techniques ont été créés avec succès.
 * @param calendars             Liste des calendriers applicatifs à créer (étape 3).
 * @param eventTypes            Liste des types de journée à créer (étape 4).
 * @param invitedUsers          Liste des utilisateurs à inviter (étape 5).
 *
 * Compteurs récapitulatifs (étape 6) :
 * @param createdCalendarsCount  Nombre d'agendas Google créés.
 * @param createdTypesCount      Nombre de types de journée créés.
 * @param invitedUsersCount      Nombre d'utilisateurs invités.
 */
data class SetupWizardUiState(
    val currentStep: WizardStep          = WizardStep.WELCOME,
    val isLoading: Boolean               = false,
    val progressMessage: String          = "",
    val errorMessage: String?            = null,

    // Admin connecté
    val adminUser: AppUser?              = null,

    // Résultats étape 2 (infrastructure)
    val configCalendarId: String?        = null,
    val holidaysCalendarId: String?      = null,
    val infraCreated: Boolean            = false,

    // Données saisies étape 3
    val calendars: List<WizardCalendar>  = emptyList(),

    // Données saisies étape 4
    val eventTypes: List<WizardEventType> = emptyList(),

    // Données saisies étape 5
    val invitedUsers: List<WizardUser>   = emptyList(),

    // Récapitulatif étape 6
    val createdCalendarsCount: Int       = 0,
    val createdTypesCount: Int           = 0,
    val invitedUsersCount: Int           = 0
)

// ---------------------------------------------------------------------------
// SetupWizardViewModel
// ---------------------------------------------------------------------------

private const val TAG = "SetupWizardVM"

/**
 * ViewModel du wizard de première configuration FamilyPlanner.
 *
 * Orchestre les 6 étapes de la configuration initiale :
 *
 * **Étape 1 — Bienvenue**
 * Aucune action côté ViewModel, simple navigation.
 *
 * **Étape 2 — Création de l'infrastructure**
 * [createInfrastructure] :
 * - Crée l'agenda Google "FamilyPlanner_Config" (couleur grise).
 * - Crée l'agenda Google "FamilyPlanner_Holidays" (couleur rouge).
 * - Injecte les IDs dans [ConfigRepository] via [ConfigRepository.setConfigCalendarId].
 * - Sauvegarde l'admin comme premier USER_DEF.
 *
 * **Étape 3 — Calendriers applicatifs**
 * [addCalendar] / [removeCalendar] / [confirmCalendars] :
 * - Gestion de la liste locale.
 * - [confirmCalendars] crée les agendas Google + les CALENDAR_DEF dans Config.
 *
 * **Étape 4 — Types de journée**
 * [addEventType] / [removeEventType] / [confirmEventTypes] :
 * - Gestion de la liste locale.
 * - [confirmEventTypes] sauvegarde les EVENT_TYPE_DEF dans Config.
 *
 * **Étape 5 — Invitation des utilisateurs**
 * [addUser] / [removeUser] / [confirmInvitations] :
 * - [confirmInvitations] crée les USER_DEF, les ACL_RULE et partage les agendas via Google Calendar ACL.
 *
 * **Étape 6 — Récapitulatif**
 * Navigation finale vers l'application principale.
 *
 * @param calendarRepository  Repository Google Calendar (création d'agendas, ACL).
 * @param configRepository    Repository de configuration (sauvegarde des entités).
 */
@HiltViewModel
class SetupWizardViewModel @Inject constructor(
    private val calendarRepository: GoogleCalendarRepository,
    private val configRepository: ConfigRepository
) : ViewModel() {

    // -----------------------------------------------------------------------
    // État
    // -----------------------------------------------------------------------

    private val _uiState = MutableStateFlow(SetupWizardUiState())

    /** État du wizard exposé à la Compose UI. */
    val uiState: StateFlow<SetupWizardUiState> = _uiState.asStateFlow()

    // -----------------------------------------------------------------------
    // Initialisation
    // -----------------------------------------------------------------------

    /**
     * Initialise le wizard avec le profil de l'admin connecté.
     * Appeler depuis AuthViewModel après la détection du premier lancement.
     *
     * @param adminUser  Profil de l'administrateur connecté.
     */
    fun initialize(adminUser: AppUser) {
        _uiState.value = _uiState.value.copy(adminUser = adminUser)
        Log.d(TAG, "initialize: wizard initialisé pour ${adminUser.googleEmail}")
    }

    // -----------------------------------------------------------------------
    // Navigation entre étapes
    // -----------------------------------------------------------------------

    /** Passe à l'étape suivante (usage interne après validation). */
    private fun goToStep(step: WizardStep) {
        _uiState.value = _uiState.value.copy(
            currentStep  = step,
            errorMessage = null,
            isLoading    = false
        )
        Log.d(TAG, "goToStep: → $step")
    }

    // -----------------------------------------------------------------------
    // ÉTAPE 1 — Bienvenue
    // -----------------------------------------------------------------------

    /**
     * Quitte l'écran de bienvenue et démarre la création de l'infrastructure.
     * Appeler depuis le bouton "Commencer la configuration".
     */
    fun startSetup() {
        goToStep(WizardStep.CREATING_INFRA)
        createInfrastructure()
    }

    // -----------------------------------------------------------------------
    // ÉTAPE 2 — Création de l'infrastructure (agendas techniques)
    // -----------------------------------------------------------------------

    /**
     * Crée automatiquement les deux agendas techniques FamilyPlanner :
     * - "FamilyPlanner_Config" (couleur grise)
     * - "FamilyPlanner_Holidays" (couleur rouge)
     *
     * Puis sauvegarde l'admin comme premier USER_DEF dans FamilyPlanner_Config.
     *
     * En cas d'erreur, reste sur l'étape 2 avec un message d'erreur et un bouton Réessayer.
     */
    private fun createInfrastructure() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading       = true,
                progressMessage = "Création de l'agenda de configuration…"
            )

            try {
                // 1. Créer FamilyPlanner_Config
                Log.d(TAG, "createInfrastructure: création de $CONFIG_CALENDAR_NAME")
                val configCalendar = calendarRepository.createCalendar(
                    name  = CONFIG_CALENDAR_NAME,
                    color = CONFIG_CALENDAR_COLOR
                )
                val configCalId = configCalendar.googleCalendarId

                // Injecter l'ID immédiatement dans ConfigRepository
                configRepository.setConfigCalendarId(configCalId)
                Log.d(TAG, "createInfrastructure: $CONFIG_CALENDAR_NAME créé ($configCalId)")

                _uiState.value = _uiState.value.copy(
                    progressMessage = "Création de l'agenda des jours fériés…"
                )

                // 2. Créer FamilyPlanner_Holidays
                Log.d(TAG, "createInfrastructure: création de $HOLIDAYS_CALENDAR_NAME")
                val holidaysCalendar = calendarRepository.createCalendar(
                    name  = HOLIDAYS_CALENDAR_NAME,
                    color = HOLIDAYS_CALENDAR_COLOR
                )
                val holidaysCalId = holidaysCalendar.googleCalendarId
                Log.d(TAG, "createInfrastructure: $HOLIDAYS_CALENDAR_NAME créé ($holidaysCalId)")

                _uiState.value = _uiState.value.copy(
                    progressMessage = "Enregistrement de l'administrateur…"
                )

                // 3. Sauvegarder l'admin comme premier USER_DEF
                val adminUser = _uiState.value.adminUser
                    ?: throw IllegalStateException("Admin non initialisé dans le wizard")

                configRepository.saveUser(adminUser)
                Log.d(TAG, "createInfrastructure: admin ${adminUser.displayName} sauvegardé")

                // 4. Mise à jour de l'état et passage à l'étape suivante
                _uiState.value = _uiState.value.copy(
                    isLoading          = false,
                    progressMessage    = "Agendas créés avec succès.",
                    infraCreated       = true,
                    configCalendarId   = configCalId,
                    holidaysCalendarId = holidaysCalId,
                    errorMessage       = null
                )

                // Pause courte pour laisser l'utilisateur voir le message de succès
                kotlinx.coroutines.delay(1000)
                goToStep(WizardStep.CALENDARS)

            } catch (e: Exception) {
                Log.e(TAG, "createInfrastructure: erreur", e)
                _uiState.value = _uiState.value.copy(
                    isLoading    = false,
                    errorMessage = "Erreur lors de la création des agendas : ${e.message}\n\nVérifiez votre connexion et réessayez."
                )
            }
        }
    }

    /** Réessaie la création de l'infrastructure (bouton Réessayer en étape 2). */
    fun retryInfrastructure() {
        createInfrastructure()
    }

    // -----------------------------------------------------------------------
    // ÉTAPE 3 — Calendriers applicatifs
    // -----------------------------------------------------------------------

    /**
     * Ajoute un calendrier applicatif à la liste (pas encore créé dans Google).
     */
    fun addCalendar(name: String, color: String) {
        if (name.isBlank()) {
            _uiState.value = _uiState.value.copy(
                errorMessage = "Le nom du calendrier ne peut pas être vide."
            )
            return
        }

        val updated = _uiState.value.calendars + WizardCalendar(name = name.trim(), color = color)
        _uiState.value = _uiState.value.copy(
            calendars    = updated,
            errorMessage = null
        )
        Log.d(TAG, "addCalendar: '$name' ajouté (total: ${updated.size})")
    }

    /**
     * Supprime un calendrier applicatif de la liste par index.
     */
    fun removeCalendar(index: Int) {
        val updated = _uiState.value.calendars.toMutableList().also { it.removeAt(index) }
        _uiState.value = _uiState.value.copy(calendars = updated)
    }

    /**
     * Crée tous les agendas Google de la liste et sauvegarde les CALENDAR_DEF.
     *
     * Chaque calendrier applicatif :
     * 1. Crée un agenda Google.
     * 2. Génère un UUID calendarId.
     * 3. Sauvegarde la CALENDAR_DEF dans FamilyPlanner_Config.
     *
     * Passe à l'étape 4 une fois tous les calendriers créés.
     */
    fun confirmCalendars() {
        val adminUser = _uiState.value.adminUser
        val calendarsToCreate = _uiState.value.calendars

        if (calendarsToCreate.isEmpty()) {
            _uiState.value = _uiState.value.copy(
                errorMessage = "Ajoutez au moins un calendrier applicatif."
            )
            return
        }

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading    = true,
                errorMessage = null
            )

            try {
                var created = 0
                for (wizard in calendarsToCreate) {
                    _uiState.value = _uiState.value.copy(
                        progressMessage = "Création de '${wizard.name}'… ($created/${calendarsToCreate.size})"
                    )

                    // 1. Créer l'agenda Google
                    val appCalendar = calendarRepository.createCalendar(
                        name  = wizard.name,
                        color = wizard.color
                    )

                    // 2. Compléter avec ownerId (l'admin)
                    val calendarWithOwner = appCalendar.copy(
                        ownerId = adminUser?.userId ?: ""
                    )

                    // 3. Sauvegarder la CALENDAR_DEF dans Config
                    configRepository.saveCalendarDef(calendarWithOwner)

                    created++
                    Log.d(TAG, "confirmCalendars: '${wizard.name}' créé (${calendarWithOwner.calendarId})")
                }

                _uiState.value = _uiState.value.copy(
                    isLoading             = false,
                    createdCalendarsCount = created
                )
                goToStep(WizardStep.EVENT_TYPES)

            } catch (e: Exception) {
                Log.e(TAG, "confirmCalendars: erreur", e)
                _uiState.value = _uiState.value.copy(
                    isLoading    = false,
                    errorMessage = "Erreur lors de la création des calendriers : ${e.message}"
                )
            }
        }
    }

    /** Passe l'étape 3 en avançant directement à l'étape 4 (si aucun calendrier à créer). */
    fun skipCalendars() {
        goToStep(WizardStep.EVENT_TYPES)
    }

    // -----------------------------------------------------------------------
    // ÉTAPE 4 — Types de journée
    // -----------------------------------------------------------------------

    /**
     * Ajoute un type de journée à la liste (pas encore sauvegardé).
     */
    fun addEventType(label: String, color: String, category: EventCategory) {
        if (label.isBlank()) {
            _uiState.value = _uiState.value.copy(
                errorMessage = "Le label du type ne peut pas être vide."
            )
            return
        }

        val updated = _uiState.value.eventTypes + WizardEventType(
            label    = label.trim(),
            color    = color,
            category = category
        )
        _uiState.value = _uiState.value.copy(
            eventTypes   = updated,
            errorMessage = null
        )
        Log.d(TAG, "addEventType: '$label' ajouté (total: ${updated.size})")
    }

    /**
     * Supprime un type de journée de la liste par index.
     */
    fun removeEventType(index: Int) {
        val updated = _uiState.value.eventTypes.toMutableList().also { it.removeAt(index) }
        _uiState.value = _uiState.value.copy(eventTypes = updated)
    }

    /**
     * Sauvegarde tous les types de journée dans FamilyPlanner_Config.
     *
     * Chaque type :
     * 1. Génère un UUID typeId.
     * 2. Sauvegarde l'EVENT_TYPE_DEF dans FamilyPlanner_Config.
     *
     * Passe à l'étape 5 une fois tous les types sauvegardés.
     */
    fun confirmEventTypes() {
        val adminUser    = _uiState.value.adminUser
        val typesToSave  = _uiState.value.eventTypes

        if (typesToSave.isEmpty()) {
            _uiState.value = _uiState.value.copy(
                errorMessage = "Ajoutez au moins un type de journée."
            )
            return
        }

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading    = true,
                errorMessage = null
            )

            try {
                var saved = 0
                for (wizard in typesToSave) {
                    _uiState.value = _uiState.value.copy(
                        progressMessage = "Sauvegarde de '${wizard.label}'… ($saved/${typesToSave.size})"
                    )

                    val eventType = EventType(
                        typeId   = UUID.randomUUID().toString(),
                        label    = wizard.label,
                        color    = wizard.color,
                        category = wizard.category,
                        ownerId  = adminUser?.userId ?: "",
                        active   = true
                    )

                    configRepository.saveEventType(eventType)
                    saved++
                    Log.d(TAG, "confirmEventTypes: '${wizard.label}' sauvegardé (${eventType.typeId})")
                }

                _uiState.value = _uiState.value.copy(
                    isLoading          = false,
                    createdTypesCount  = saved
                )
                goToStep(WizardStep.INVITE_USERS)

            } catch (e: Exception) {
                Log.e(TAG, "confirmEventTypes: erreur", e)
                _uiState.value = _uiState.value.copy(
                    isLoading    = false,
                    errorMessage = "Erreur lors de la sauvegarde des types : ${e.message}"
                )
            }
        }
    }

    /** Passe l'étape 4 sans créer de types. */
    fun skipEventTypes() {
        goToStep(WizardStep.INVITE_USERS)
    }

    // -----------------------------------------------------------------------
    // ÉTAPE 5 — Invitation des utilisateurs
    // -----------------------------------------------------------------------

    /**
     * Ajoute un utilisateur à inviter (pas encore créé dans Config).
     */
    fun addUser(displayName: String, googleEmail: String, role: AclRole) {
        if (displayName.isBlank() || googleEmail.isBlank()) {
            _uiState.value = _uiState.value.copy(
                errorMessage = "Le nom et l'email sont obligatoires."
            )
            return
        }

        // Vérification doublon email
        if (_uiState.value.invitedUsers.any { it.googleEmail.equals(googleEmail, ignoreCase = true) }) {
            _uiState.value = _uiState.value.copy(
                errorMessage = "Cet email est déjà dans la liste."
            )
            return
        }

        val updated = _uiState.value.invitedUsers + WizardUser(
            displayName = displayName.trim(),
            googleEmail = googleEmail.trim().lowercase(),
            role        = role
        )
        _uiState.value = _uiState.value.copy(
            invitedUsers = updated,
            errorMessage = null
        )
        Log.d(TAG, "addUser: '$displayName' ($googleEmail) ajouté")
    }

    /**
     * Supprime un utilisateur de la liste à inviter par index.
     */
    fun removeUser(index: Int) {
        val updated = _uiState.value.invitedUsers.toMutableList().also { it.removeAt(index) }
        _uiState.value = _uiState.value.copy(invitedUsers = updated)
    }

    /**
     * Invite tous les utilisateurs de la liste :
     *
     * Pour chaque utilisateur :
     * 1. Crée un USER_DEF dans FamilyPlanner_Config.
     * 2. Crée des ACL_RULE pour chaque calendrier applicatif.
     * 3. Partage les agendas Google via Google Calendar ACL API.
     *
     * Passe à l'étape 6 (récapitulatif) une fois terminé.
     */
    fun confirmInvitations() {
        val usersToInvite = _uiState.value.invitedUsers

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                isLoading    = true,
                errorMessage = null
            )

            try {
                // Charger la config pour obtenir la liste des calendriers créés
                val config = configRepository.loadConfig()
                var invited = 0

                for (wizard in usersToInvite) {
                    _uiState.value = _uiState.value.copy(
                        progressMessage = "Invitation de ${wizard.displayName}…"
                    )

                    // 1. Créer le USER_DEF
                    val newUser = AppUser(
                        userId      = UUID.randomUUID().toString(),
                        displayName = wizard.displayName,
                        googleEmail = wizard.googleEmail,
                        isAdmin     = false
                    )
                    configRepository.saveUser(newUser)

                    // 2. Pour chaque calendrier : créer ACL_RULE + partager via Google ACL
                    for (calendar in config.calendars) {
                        // Sauvegarder la règle dans Config
                        val aclRule = AclRule(
                            calendarId = calendar.calendarId,
                            userId     = newUser.userId,
                            role       = wizard.role
                        )
                        configRepository.saveAclRule(aclRule)

                        // Partager l'agenda Google via ACL API
                        val googleRole = when (wizard.role) {
                            AclRole.READER -> "reader"
                            AclRole.WRITER -> "writer"
                            AclRole.ADMIN  -> "owner"
                        }
                        calendarRepository.setAcl(
                            googleCalendarId = calendar.googleCalendarId,
                            googleEmail      = wizard.googleEmail,
                            role             = googleRole
                        )

                        Log.d(TAG, "confirmInvitations: ${wizard.googleEmail} → ${calendar.name} ($googleRole)")
                    }

                    invited++
                    Log.d(TAG, "confirmInvitations: ${wizard.displayName} invité (${newUser.userId})")
                }

                _uiState.value = _uiState.value.copy(
                    isLoading         = false,
                    invitedUsersCount = invited
                )
                goToStep(WizardStep.SUMMARY)

            } catch (e: Exception) {
                Log.e(TAG, "confirmInvitations: erreur", e)
                _uiState.value = _uiState.value.copy(
                    isLoading    = false,
                    errorMessage = "Erreur lors des invitations : ${e.message}"
                )
            }
        }
    }

    /** Passe l'étape 5 sans inviter d'utilisateurs. */
    fun skipInvitations() {
        goToStep(WizardStep.SUMMARY)
    }

    // -----------------------------------------------------------------------
    // ÉTAPE 6 — Récapitulatif / Fin
    // -----------------------------------------------------------------------

    /**
     * Indique que l'utilisateur a cliqué "Accéder à l'application".
     * Le ViewModel ne gère pas la navigation directe — c'est un callback UI.
     * Utiliser [uiState.currentStep == WizardStep.SUMMARY] dans la Compose UI pour naviguer.
     */
    fun finishSetup() {
        Log.d(TAG, "finishSetup: configuration terminée !")
        // Navigation gérée par la Compose UI via LaunchedEffect sur currentStep
    }

    // -----------------------------------------------------------------------
    // Utilitaires
    // -----------------------------------------------------------------------

    /** Efface le message d'erreur affiché. */
    fun clearError() {
        _uiState.value = _uiState.value.copy(errorMessage = null)
    }
}
