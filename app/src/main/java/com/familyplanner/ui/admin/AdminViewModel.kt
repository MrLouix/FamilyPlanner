package com.familyplanner.ui.admin

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.familyplanner.data.model.AclRole
import com.familyplanner.data.model.AclRule
import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.model.AppConfig
import com.familyplanner.data.model.AppUser
import com.familyplanner.data.model.EventCategory
import com.familyplanner.data.model.EventType
import com.familyplanner.data.repository.ConfigRepository
import com.familyplanner.data.repository.GoogleCalendarRepository
import com.familyplanner.data.repository.HOLIDAYS_CALENDAR_NAME
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.util.UUID
import javax.inject.Inject

// ---------------------------------------------------------------------------
// AdminUiState
// ---------------------------------------------------------------------------

/**
 * État UI global de l'interface d'administration.
 *
 * @param isLoading           Opération asynchrone en cours.
 * @param errorMessage        Message d'erreur (null = pas d'erreur).
 * @param successMessage      Message de succès (null = pas de message).
 * @param config              Configuration complète chargée depuis FamilyPlanner_Config.
 * @param googleCalendars     Liste des agendas Google (pour la gestion des calendriers).
 * @param holidays            Événements jours fériés dans FamilyPlanner_Holidays.
 * @param holidaysCalendarId  ID Google de l'agenda FamilyPlanner_Holidays.
 */
data class AdminUiState(
    val isLoading: Boolean          = false,
    val errorMessage: String?       = null,
    val successMessage: String?     = null,
    val config: AppConfig?          = null,
    val googleCalendars: List<AppCalendar> = emptyList(),
    val holidays: List<HolidayEntry>      = emptyList(),
    val holidaysCalendarId: String?       = null
)

/**
 * Représentation d'un jour férié pour l'interface d'administration.
 *
 * @param googleEventId ID de l'événement Google Calendar.
 * @param label         Libellé du jour férié (ex. "Noël", "1er mai").
 * @param date          Date du jour férié.
 */
data class HolidayEntry(
    val googleEventId: String,
    val label: String,
    val date: LocalDate
)

// ---------------------------------------------------------------------------
// AdminViewModel
// ---------------------------------------------------------------------------

private const val TAG = "AdminViewModel"

/**
 * ViewModel orchestrateur de l'interface d'administration FamilyPlanner.
 *
 * Gère les données de configuration pour :
 * - **Utilisateurs** : chargement, ajout, suppression, modification de rôle.
 * - **Calendriers** : liste des agendas Google + des CALENDAR_DEF, renommage, suppression.
 * - **Types de journée** : CRUD complet avec suppression sécurisée (vérification des usages).
 * - **Jours fériés** : chargement, ajout et suppression dans FamilyPlanner_Holidays.
 *
 * Toutes les opérations communiquent avec [ConfigRepository] (données de config) et
 * [GoogleCalendarRepository] (agendas Google, ACL, événements).
 *
 * @param configRepository    Repository de configuration FamilyPlanner.
 * @param calendarRepository  Repository Google Calendar.
 */
@HiltViewModel
class AdminViewModel @Inject constructor(
    private val configRepository: ConfigRepository,
    private val calendarRepository: GoogleCalendarRepository
) : ViewModel() {

    // -----------------------------------------------------------------------
    // État
    // -----------------------------------------------------------------------

    private val _uiState = MutableStateFlow(AdminUiState())

    /** État UI de l'administration exposé à la Compose UI. */
    val uiState: StateFlow<AdminUiState> = _uiState.asStateFlow()

    // -----------------------------------------------------------------------
    // Initialisation
    // -----------------------------------------------------------------------

    init {
        loadAll()
    }

    /**
     * Charge toutes les données nécessaires à l'interface d'administration :
     * - Configuration complète depuis FamilyPlanner_Config.
     * - Liste des agendas Google (pour la gestion des calendriers).
     * - Jours fériés depuis FamilyPlanner_Holidays.
     */
    fun loadAll() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
            try {
                val config = configRepository.loadConfig()
                val googleCalendars = calendarRepository.listCalendars()

                // Trouver l'agenda FamilyPlanner_Holidays
                val holidaysCal = googleCalendars.firstOrNull { it.name == HOLIDAYS_CALENDAR_NAME }
                val holidayEntries = if (holidaysCal != null) {
                    loadHolidays(holidaysCal.googleCalendarId)
                } else emptyList()

                _uiState.value = _uiState.value.copy(
                    isLoading           = false,
                    config              = config,
                    googleCalendars     = googleCalendars,
                    holidays            = holidayEntries,
                    holidaysCalendarId  = holidaysCal?.googleCalendarId
                )
                Log.d(TAG, "loadAll: config chargée — ${config.users.size} users, " +
                    "${config.calendars.size} calendriers, ${config.eventTypes.size} types, " +
                    "${holidayEntries.size} jours fériés")
            } catch (e: Exception) {
                Log.e(TAG, "loadAll: erreur", e)
                _uiState.value = _uiState.value.copy(
                    isLoading    = false,
                    errorMessage = "Impossible de charger la configuration : ${e.message}"
                )
            }
        }
    }

    // -----------------------------------------------------------------------
    // Helpers privés
    // -----------------------------------------------------------------------

    /**
     * Charge les jours fériés depuis FamilyPlanner_Holidays (événements sur 3 ans).
     */
    private suspend fun loadHolidays(googleCalendarId: String): List<HolidayEntry> {
        val startDate = LocalDate.now().minusYears(1)
        val endDate   = LocalDate.now().plusYears(2)
        return try {
            calendarRepository.getEvents(googleCalendarId, startDate, endDate)
                .map { event ->
                    HolidayEntry(
                        googleEventId = event.googleEventId,
                        label         = event.note.ifBlank { "Jour férié" },
                        date          = event.date
                    )
                }
                .sortedBy { it.date }
        } catch (e: Exception) {
            Log.w(TAG, "loadHolidays: impossible de charger les jours fériés", e)
            emptyList()
        }
    }

    // -----------------------------------------------------------------------
    // Gestion des utilisateurs
    // -----------------------------------------------------------------------

    /**
     * Ajoute un nouvel utilisateur dans FamilyPlanner_Config.
     *
     * Crée le USER_DEF et les ACL_RULE pour tous les calendriers existants.
     *
     * @param displayName  Nom affiché de l'utilisateur.
     * @param googleEmail  Email Google de l'utilisateur.
     * @param isAdmin      true si l'utilisateur doit avoir les droits d'administration.
     * @param defaultRole  Rôle ACL appliqué sur tous les calendriers applicatifs.
     */
    fun addUser(
        displayName: String,
        googleEmail: String,
        isAdmin: Boolean = false,
        defaultRole: AclRole = AclRole.WRITER
    ) {
        if (displayName.isBlank() || googleEmail.isBlank()) {
            setError("Le nom et l'email sont obligatoires.")
            return
        }

        val config = _uiState.value.config ?: run {
            setError("Configuration non chargée.")
            return
        }

        // Vérifier doublon email
        if (config.users.any { it.googleEmail.equals(googleEmail, ignoreCase = true) }) {
            setError("Un utilisateur avec cet email existe déjà.")
            return
        }

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
            try {
                val newUser = AppUser(
                    userId      = UUID.randomUUID().toString(),
                    displayName = displayName.trim(),
                    googleEmail = googleEmail.trim().lowercase(),
                    isAdmin     = isAdmin
                )
                configRepository.saveUser(newUser)

                // Créer les ACL_RULE pour chaque calendrier applicatif
                for (calendar in config.calendars) {
                    val aclRule = AclRule(
                        calendarId = calendar.calendarId,
                        userId     = newUser.userId,
                        role       = defaultRole
                    )
                    configRepository.saveAclRule(aclRule)

                    // Partager l'agenda Google
                    val googleRole = aclRoleToGoogleRole(defaultRole)
                    calendarRepository.setAcl(
                        googleCalendarId = calendar.googleCalendarId,
                        googleEmail      = googleEmail.trim().lowercase(),
                        role             = googleRole
                    )
                }

                Log.d(TAG, "addUser: ${newUser.displayName} ajouté (${newUser.userId})")
                setSuccess("Utilisateur \"${newUser.displayName}\" ajouté avec succès.")
                loadAll()
            } catch (e: Exception) {
                Log.e(TAG, "addUser: erreur", e)
                _uiState.value = _uiState.value.copy(
                    isLoading    = false,
                    errorMessage = "Impossible d'ajouter l'utilisateur : ${e.message}"
                )
            }
        }
    }

    /**
     * Supprime un utilisateur de FamilyPlanner_Config.
     *
     * Supprime le USER_DEF, toutes les ACL_RULE associées, et révoque les partages Google.
     *
     * @param userId  UUID de l'utilisateur à supprimer.
     */
    fun deleteUser(userId: String) {
        val config = _uiState.value.config ?: return
        val user   = config.users.firstOrNull { it.userId == userId } ?: return

        // Sécurité : ne pas supprimer le dernier admin
        val adminCount = config.users.count { it.isAdmin }
        if (user.isAdmin && adminCount <= 1) {
            setError("Impossible de supprimer le dernier administrateur.")
            return
        }

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
            try {
                // Supprimer toutes les ACL_RULE de cet utilisateur + révoquer le partage Google
                val userAclRules = config.aclRules.filter { it.userId == userId }
                for (rule in userAclRules) {
                    configRepository.deleteAclRule(rule.calendarId, userId)
                    // Trouver le googleCalendarId correspondant
                    val calendar = config.calendars.firstOrNull { it.calendarId == rule.calendarId }
                    if (calendar != null) {
                        try {
                            calendarRepository.removeAcl(calendar.googleCalendarId, user.googleEmail)
                        } catch (aclEx: Exception) {
                            Log.w(TAG, "deleteUser: impossible de révoquer ACL Google pour ${user.googleEmail}", aclEx)
                        }
                    }
                }

                configRepository.deleteUser(userId)
                Log.d(TAG, "deleteUser: ${user.displayName} supprimé")
                setSuccess("Utilisateur \"${user.displayName}\" supprimé.")
                loadAll()
            } catch (e: Exception) {
                Log.e(TAG, "deleteUser: erreur", e)
                _uiState.value = _uiState.value.copy(
                    isLoading    = false,
                    errorMessage = "Impossible de supprimer l'utilisateur : ${e.message}"
                )
            }
        }
    }

    /**
     * Modifie le rôle d'un utilisateur sur un calendrier applicatif.
     *
     * Met à jour l'ACL_RULE dans Config et le partage Google Calendar.
     *
     * @param userId      UUID de l'utilisateur.
     * @param calendarId  UUID du calendrier applicatif (calendarId interne).
     * @param newRole     Nouveau rôle ACL.
     */
    fun updateUserRole(userId: String, calendarId: String, newRole: AclRole) {
        val config = _uiState.value.config ?: return
        val user     = config.users.firstOrNull { it.userId == userId } ?: return
        val calendar = config.calendars.firstOrNull { it.calendarId == calendarId } ?: return

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
            try {
                val updatedRule = AclRule(
                    calendarId = calendarId,
                    userId     = userId,
                    role       = newRole
                )
                configRepository.saveAclRule(updatedRule)
                calendarRepository.setAcl(
                    googleCalendarId = calendar.googleCalendarId,
                    googleEmail      = user.googleEmail,
                    role             = aclRoleToGoogleRole(newRole)
                )
                Log.d(TAG, "updateUserRole: ${user.displayName} → $newRole sur ${calendar.name}")
                setSuccess("Rôle mis à jour pour \"${user.displayName}\".")
                loadAll()
            } catch (e: Exception) {
                Log.e(TAG, "updateUserRole: erreur", e)
                _uiState.value = _uiState.value.copy(
                    isLoading    = false,
                    errorMessage = "Impossible de modifier le rôle : ${e.message}"
                )
            }
        }
    }

    /**
     * Modifie le statut admin d'un utilisateur.
     *
     * @param userId    UUID de l'utilisateur.
     * @param isAdmin   Nouveau statut admin.
     */
    fun updateUserAdminStatus(userId: String, isAdmin: Boolean) {
        val config = _uiState.value.config ?: return
        val user   = config.users.firstOrNull { it.userId == userId } ?: return

        // Sécurité : ne pas retirer le statut admin du dernier admin
        if (!isAdmin && user.isAdmin && config.users.count { it.isAdmin } <= 1) {
            setError("Impossible de retirer les droits du dernier administrateur.")
            return
        }

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
            try {
                val updatedUser = user.copy(isAdmin = isAdmin)
                configRepository.saveUser(updatedUser)
                Log.d(TAG, "updateUserAdminStatus: ${user.displayName} isAdmin=$isAdmin")
                setSuccess("Droits admin mis à jour pour \"${user.displayName}\".")
                loadAll()
            } catch (e: Exception) {
                Log.e(TAG, "updateUserAdminStatus: erreur", e)
                _uiState.value = _uiState.value.copy(
                    isLoading    = false,
                    errorMessage = "Impossible de modifier les droits : ${e.message}"
                )
            }
        }
    }

    // -----------------------------------------------------------------------
    // Gestion des calendriers
    // -----------------------------------------------------------------------

    /**
     * Renomme un calendrier applicatif.
     *
     * Met à jour le nom dans l'agenda Google ET dans la CALENDAR_DEF.
     *
     * @param calendarId  UUID interne du calendrier.
     * @param newName     Nouveau nom.
     */
    fun renameCalendar(calendarId: String, newName: String) {
        if (newName.isBlank()) {
            setError("Le nom ne peut pas être vide.")
            return
        }

        val config   = _uiState.value.config ?: return
        val calendar = config.calendars.firstOrNull { it.calendarId == calendarId } ?: return

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
            try {
                // Renommer dans Google Calendar
                calendarRepository.renameCalendar(calendar.googleCalendarId, newName.trim())
                // Mettre à jour la CALENDAR_DEF
                configRepository.saveCalendarDef(calendar.copy(name = newName.trim()))
                Log.d(TAG, "renameCalendar: '${calendar.name}' → '$newName'")
                setSuccess("Calendrier renommé en \"$newName\".")
                loadAll()
            } catch (e: Exception) {
                Log.e(TAG, "renameCalendar: erreur", e)
                _uiState.value = _uiState.value.copy(
                    isLoading    = false,
                    errorMessage = "Impossible de renommer le calendrier : ${e.message}"
                )
            }
        }
    }

    /**
     * Supprime un calendrier applicatif.
     *
     * Supprime l'agenda Google, la CALENDAR_DEF et toutes les ACL_RULE associées.
     *
     * @param calendarId  UUID interne du calendrier.
     */
    fun deleteCalendar(calendarId: String) {
        val config   = _uiState.value.config ?: return
        val calendar = config.calendars.firstOrNull { it.calendarId == calendarId } ?: return

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
            try {
                // Supprimer les ACL_RULE associées
                val calAclRules = config.aclRules.filter { it.calendarId == calendarId }
                for (rule in calAclRules) {
                    configRepository.deleteAclRule(calendarId, rule.userId)
                }

                // Supprimer l'agenda Google
                calendarRepository.deleteCalendar(calendar.googleCalendarId)
                // Supprimer la CALENDAR_DEF
                configRepository.deleteCalendarDef(calendarId)

                Log.d(TAG, "deleteCalendar: '${calendar.name}' supprimé")
                setSuccess("Calendrier \"${calendar.name}\" supprimé.")
                loadAll()
            } catch (e: Exception) {
                Log.e(TAG, "deleteCalendar: erreur", e)
                _uiState.value = _uiState.value.copy(
                    isLoading    = false,
                    errorMessage = "Impossible de supprimer le calendrier : ${e.message}"
                )
            }
        }
    }

    // -----------------------------------------------------------------------
    // Gestion des types de journée
    // -----------------------------------------------------------------------

    /**
     * Crée un nouveau type de journée.
     *
     * @param label     Libellé du type.
     * @param color     Couleur hexadécimale (ex. "#4285F4").
     * @param category  Catégorie ([EventCategory]).
     * @param ownerId   UUID du propriétaire (généralement l'admin connecté).
     */
    fun addEventType(
        label: String,
        color: String,
        category: EventCategory,
        ownerId: String
    ) {
        if (label.isBlank()) {
            setError("Le libellé ne peut pas être vide.")
            return
        }

        val config = _uiState.value.config ?: run {
            setError("Configuration non chargée.")
            return
        }

        // Vérifier doublon label
        if (config.eventTypes.any { it.label.equals(label, ignoreCase = true) && it.active }) {
            setError("Un type avec ce libellé existe déjà.")
            return
        }

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
            try {
                val newType = EventType(
                    typeId   = UUID.randomUUID().toString(),
                    label    = label.trim(),
                    color    = color,
                    category = category,
                    ownerId  = ownerId,
                    active   = true
                )
                configRepository.saveEventType(newType)
                Log.d(TAG, "addEventType: '${newType.label}' créé (${newType.typeId})")
                setSuccess("Type \"${newType.label}\" créé.")
                loadAll()
            } catch (e: Exception) {
                Log.e(TAG, "addEventType: erreur", e)
                _uiState.value = _uiState.value.copy(
                    isLoading    = false,
                    errorMessage = "Impossible de créer le type : ${e.message}"
                )
            }
        }
    }

    /**
     * Met à jour un type de journée existant.
     *
     * @param eventType  Type de journée modifié (avec le même typeId).
     */
    fun updateEventType(eventType: EventType) {
        if (eventType.label.isBlank()) {
            setError("Le libellé ne peut pas être vide.")
            return
        }

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
            try {
                configRepository.saveEventType(eventType)
                Log.d(TAG, "updateEventType: '${eventType.label}' mis à jour")
                setSuccess("Type \"${eventType.label}\" mis à jour.")
                loadAll()
            } catch (e: Exception) {
                Log.e(TAG, "updateEventType: erreur", e)
                _uiState.value = _uiState.value.copy(
                    isLoading    = false,
                    errorMessage = "Impossible de mettre à jour le type : ${e.message}"
                )
            }
        }
    }

    /**
     * Suppression sécurisée d'un type de journée.
     *
     * Avant la suppression physique, vérifie si des événements utilisent ce type.
     * Si des événements existent, la suppression est refusée avec un message explicatif.
     * Si aucun événement, supprime l'EVENT_TYPE_DEF.
     *
     * @param typeId  UUID du type à supprimer.
     * @param force   Si true, supprime même si des événements existent (usage interne).
     */
    fun deleteEventTypeSafe(typeId: String, force: Boolean = false) {
        val config    = _uiState.value.config ?: return
        val eventType = config.eventTypes.firstOrNull { it.typeId == typeId } ?: return

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
            try {
                if (!force) {
                    // Vérifier les usages dans tous les calendriers Google
                    val googleCalendarIds = config.calendars.map { it.googleCalendarId }
                    val usages = calendarRepository.findEventsByTypeId(googleCalendarIds, typeId)

                    if (usages.isNotEmpty()) {
                        _uiState.value = _uiState.value.copy(
                            isLoading    = false,
                            errorMessage = "Ce type est utilisé par ${usages.size} événement(s). " +
                                "Supprimez d'abord ces événements ou choisissez \"Forcer la suppression\"."
                        )
                        return@launch
                    }
                }

                configRepository.deleteEventType(typeId)
                Log.d(TAG, "deleteEventTypeSafe: '${eventType.label}' supprimé (force=$force)")
                setSuccess("Type \"${eventType.label}\" supprimé.")
                loadAll()
            } catch (e: Exception) {
                Log.e(TAG, "deleteEventTypeSafe: erreur", e)
                _uiState.value = _uiState.value.copy(
                    isLoading    = false,
                    errorMessage = "Impossible de supprimer le type : ${e.message}"
                )
            }
        }
    }

    // -----------------------------------------------------------------------
    // Gestion des jours fériés
    // -----------------------------------------------------------------------

    /**
     * Ajoute un jour férié dans FamilyPlanner_Holidays.
     *
     * @param label   Libellé du jour férié (ex. "Noël").
     * @param date    Date du jour férié.
     * @param userId  UUID de l'utilisateur qui crée l'entrée.
     */
    fun addHoliday(label: String, date: LocalDate, userId: String) {
        if (label.isBlank()) {
            setError("Le libellé du jour férié ne peut pas être vide.")
            return
        }

        val holidaysCalId = _uiState.value.holidaysCalendarId ?: run {
            setError("L'agenda FamilyPlanner_Holidays est introuvable.")
            return
        }

        // Vérifier doublon (même date)
        if (_uiState.value.holidays.any { it.date == date }) {
            setError("Un jour férié existe déjà pour cette date (${date}).")
            return
        }

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
            try {
                // On utilise une typeId vide pour les jours fériés (pas de type applicatif)
                calendarRepository.createEvent(
                    googleCalendarId = holidaysCalId,
                    date             = date,
                    typeId           = "HOLIDAY",
                    calendarId       = "holidays",
                    userId           = userId,
                    note             = label.trim()
                )
                Log.d(TAG, "addHoliday: '$label' le $date")
                setSuccess("Jour férié \"$label\" ajouté.")
                loadAll()
            } catch (e: Exception) {
                Log.e(TAG, "addHoliday: erreur", e)
                _uiState.value = _uiState.value.copy(
                    isLoading    = false,
                    errorMessage = "Impossible d'ajouter le jour férié : ${e.message}"
                )
            }
        }
    }

    /**
     * Supprime un jour férié de FamilyPlanner_Holidays.
     *
     * @param googleEventId  ID Google de l'événement à supprimer.
     * @param label          Libellé (pour le message de confirmation).
     */
    fun deleteHoliday(googleEventId: String, label: String) {
        val holidaysCalId = _uiState.value.holidaysCalendarId ?: run {
            setError("L'agenda FamilyPlanner_Holidays est introuvable.")
            return
        }

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isLoading = true, errorMessage = null)
            try {
                calendarRepository.deleteEvent(googleEventId, holidaysCalId)
                Log.d(TAG, "deleteHoliday: '$label' supprimé ($googleEventId)")
                setSuccess("Jour férié \"$label\" supprimé.")
                loadAll()
            } catch (e: Exception) {
                Log.e(TAG, "deleteHoliday: erreur", e)
                _uiState.value = _uiState.value.copy(
                    isLoading    = false,
                    errorMessage = "Impossible de supprimer le jour férié : ${e.message}"
                )
            }
        }
    }

    // -----------------------------------------------------------------------
    // Utilitaires
    // -----------------------------------------------------------------------

    /** Efface le message d'erreur affiché. */
    fun clearError() {
        _uiState.value = _uiState.value.copy(errorMessage = null)
    }

    /** Efface le message de succès affiché. */
    fun clearSuccess() {
        _uiState.value = _uiState.value.copy(successMessage = null)
    }

    private fun setError(message: String) {
        _uiState.value = _uiState.value.copy(isLoading = false, errorMessage = message)
    }

    private fun setSuccess(message: String) {
        _uiState.value = _uiState.value.copy(successMessage = message)
    }

    private fun aclRoleToGoogleRole(role: AclRole): String = when (role) {
        AclRole.READER -> "reader"
        AclRole.WRITER -> "writer"
        AclRole.ADMIN  -> "owner"
    }
}
