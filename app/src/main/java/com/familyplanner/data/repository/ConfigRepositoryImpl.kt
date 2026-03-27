package com.familyplanner.data.repository

import android.util.Log
import com.familyplanner.data.model.AclRole
import com.familyplanner.data.model.AclRule
import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.model.AppConfig
import com.familyplanner.data.model.AppUser
import com.familyplanner.data.model.EventCategory
import com.familyplanner.data.model.EventType
import com.google.api.client.util.DateTime
import com.google.api.services.calendar.Calendar
import com.google.api.services.calendar.model.Event
import com.google.api.services.calendar.model.Event.ExtendedProperties
import com.google.api.services.calendar.model.EventDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

// ---------------------------------------------------------------------------
// Constantes
// ---------------------------------------------------------------------------

private const val TAG = "ConfigRepository"

/** Nom de l'agenda Google de configuration — ne jamais modifier. */
const val CONFIG_CALENDAR_NAME = "FamilyPlanner_Config"

/** Nom de l'agenda Google des jours fériés. */
const val HOLIDAYS_CALENDAR_NAME = "FamilyPlanner_Holidays"

/** Couleur de l'agenda Config (gris neutre). */
const val CONFIG_CALENDAR_COLOR = "#616161"

/** Couleur de l'agenda Holidays (rouge). */
const val HOLIDAYS_CALENDAR_COLOR = "#D50000"

/** Tag applicatif dans extendedProperties.private pour identifier nos entrées de config. */
private const val APP_TAG = "familyplanner_config"

/** Clé du type d'entrée de configuration dans extendedProperties.private. */
private const val KEY_FP_TYPE = "fpType"

/** Valeurs possibles de fpType. */
private const val TYPE_USER_DEF       = "USER_DEF"
private const val TYPE_CALENDAR_DEF   = "CALENDAR_DEF"
private const val TYPE_EVENT_TYPE_DEF = "EVENT_TYPE_DEF"
private const val TYPE_ACL_RULE       = "ACL_RULE"

/** Date fixe utilisée pour les événements de config (01/01/2000, dans le passé, hors de la vue). */
private val CONFIG_DATE: String = "2000-01-01"

private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

// ---------------------------------------------------------------------------
// ConfigRepositoryImpl
// ---------------------------------------------------------------------------

/**
 * Implémentation de [ConfigRepository] via l'API Google Calendar REST v3.
 *
 * **Stockage :**
 * - Toutes les entrées de configuration sont des événements all-day dans
 *   l'agenda "FamilyPlanner_Config".
 * - La date des événements est fixée au 01/01/2000 (dans le passé, invisible
 *   dans la vue calendrier de l'utilisateur).
 * - Les données sont sérialisées en JSON dans `extendedProperties.private.data`.
 *
 * **Identification :**
 * - `extendedProperties.private.app = "familyplanner_config"` (tag applicatif)
 * - `extendedProperties.private.fpType = "USER_DEF"|"CALENDAR_DEF"|...`
 * - `extendedProperties.private.id = userId|calendarId|typeId|"calendarId:userId"` (pour lookup)
 *
 * @param calendarService  Client Google Calendar API injecté via Hilt.
 */
@Singleton
class ConfigRepositoryImpl @Inject constructor(
    private val calendarService: Calendar
) : ConfigRepository {

    /**
     * ID Google de l'agenda FamilyPlanner_Config.
     * Injecté après sa création (SetupWizard) ou détecté via [findConfigCalendarId].
     */
    private var configCalendarId: String? = null

    // -----------------------------------------------------------------------
    // isFirstLaunch
    // -----------------------------------------------------------------------

    /**
     * Vérifie l'absence de FamilyPlanner_Config dans la CalendarList de l'utilisateur.
     *
     * @return true si FamilyPlanner_Config n'existe pas (premier lancement).
     */
    override suspend fun isFirstLaunch(): Boolean = withContext(Dispatchers.IO) {
        try {
            findConfigCalendarId() == null
        } catch (e: Exception) {
            Log.e(TAG, "isFirstLaunch: erreur lors de la vérification", e)
            true // En cas d'erreur, on considère que c'est le premier lancement
        }
    }

    // -----------------------------------------------------------------------
    // loadConfig
    // -----------------------------------------------------------------------

    /**
     * Charge la configuration complète depuis FamilyPlanner_Config.
     *
     * Parcourt tous les événements de l'agenda config et reconstruit
     * les listes de users, calendars, eventTypes et aclRules.
     */
    override suspend fun loadConfig(): AppConfig = withContext(Dispatchers.IO) {
        val calId = getOrFindConfigCalendarId()
            ?: throw IllegalStateException("FamilyPlanner_Config introuvable. Premier lancement ?")

        val users      = mutableListOf<com.familyplanner.data.model.AppUser>()
        val calendars  = mutableListOf<AppCalendar>()
        val eventTypes = mutableListOf<EventType>()
        val aclRules   = mutableListOf<AclRule>()

        // Récupération de tous les événements de l'agenda config
        // On utilise un filtre privé extendedProperty pour ne récupérer que nos entrées
        var pageToken: String? = null
        do {
            val request = calendarService.events().list(calId)
                .setPrivateExtendedProperty(listOf("app=$APP_TAG"))
                .setShowDeleted(false)
                .also { req -> pageToken?.let { req.pageToken = it } }

            val response = request.execute()
            pageToken = response.nextPageToken

            response.items?.forEach { event ->
                try {
                    val props = event.extendedProperties?.private ?: return@forEach
                    val fpType = props[KEY_FP_TYPE] ?: return@forEach
                    val dataStr = props["data"] ?: return@forEach
                    val data = JSONObject(dataStr)

                    when (fpType) {
                        TYPE_USER_DEF -> {
                            users.add(parseUser(data))
                        }
                        TYPE_CALENDAR_DEF -> {
                            calendars.add(parseCalendar(data))
                        }
                        TYPE_EVENT_TYPE_DEF -> {
                            eventTypes.add(parseEventType(data))
                        }
                        TYPE_ACL_RULE -> {
                            aclRules.add(parseAclRule(data))
                        }
                        else -> {
                            Log.w(TAG, "loadConfig: fpType inconnu '$fpType', ignoré")
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "loadConfig: événement mal formé ${event.id}, ignoré", e)
                }
            }
        } while (pageToken != null)

        Log.d(TAG, "loadConfig: ${users.size} users, ${calendars.size} calendars, " +
                   "${eventTypes.size} types, ${aclRules.size} acl")

        AppConfig(
            users      = users,
            calendars  = calendars,
            eventTypes = eventTypes,
            aclRules   = aclRules
        )
    }

    // -----------------------------------------------------------------------
    // CRUD — User
    // -----------------------------------------------------------------------

    override suspend fun saveUser(user: com.familyplanner.data.model.AppUser) {
        withContext(Dispatchers.IO) {
            val calId = getOrFindConfigCalendarId()
                ?: throw IllegalStateException("FamilyPlanner_Config introuvable")

            // Supprimer l'ancienne entrée si elle existe
            findEventByTypeAndId(calId, TYPE_USER_DEF, user.userId)?.let { existingId ->
                calendarService.events().delete(calId, existingId).execute()
                Log.d(TAG, "saveUser: ancienne entrée supprimée (${user.userId})")
            }

            val data = JSONObject().apply {
                put("type",        TYPE_USER_DEF)
                put("userId",      user.userId)
                put("displayName", user.displayName)
                put("googleEmail", user.googleEmail)
                put("isAdmin",     user.isAdmin)
            }

            insertConfigEvent(
                calId   = calId,
                fpType  = TYPE_USER_DEF,
                id      = user.userId,
                summary = "USER: ${user.displayName}",
                data    = data
            )
            Log.d(TAG, "saveUser: ${user.displayName} (${user.userId}) sauvegardé")
        }
    }

    override suspend fun deleteUser(userId: String) {
        withContext(Dispatchers.IO) {
            val calId = getOrFindConfigCalendarId() ?: return@withContext
            findEventByTypeAndId(calId, TYPE_USER_DEF, userId)?.let { eventId ->
                calendarService.events().delete(calId, eventId).execute()
                Log.d(TAG, "deleteUser: $userId supprimé")
            }
        }
    }

    // -----------------------------------------------------------------------
    // CRUD — CalendarDef
    // -----------------------------------------------------------------------

    override suspend fun saveCalendarDef(calendar: AppCalendar) {
        withContext(Dispatchers.IO) {
            val calId = getOrFindConfigCalendarId()
                ?: throw IllegalStateException("FamilyPlanner_Config introuvable")

            findEventByTypeAndId(calId, TYPE_CALENDAR_DEF, calendar.calendarId)?.let { existingId ->
                calendarService.events().delete(calId, existingId).execute()
            }

            val data = JSONObject().apply {
                put("type",             TYPE_CALENDAR_DEF)
                put("calendarId",       calendar.calendarId)
                put("name",             calendar.name)
                put("color",            calendar.color)
                put("googleCalendarId", calendar.googleCalendarId)
                put("ownerId",          calendar.ownerId)
            }

            insertConfigEvent(
                calId   = calId,
                fpType  = TYPE_CALENDAR_DEF,
                id      = calendar.calendarId,
                summary = "CAL: ${calendar.name}",
                data    = data
            )
            Log.d(TAG, "saveCalendarDef: ${calendar.name} (${calendar.calendarId}) sauvegardé")
        }
    }

    override suspend fun deleteCalendarDef(calendarId: String) {
        withContext(Dispatchers.IO) {
            val calId = getOrFindConfigCalendarId() ?: return@withContext
            findEventByTypeAndId(calId, TYPE_CALENDAR_DEF, calendarId)?.let { eventId ->
                calendarService.events().delete(calId, eventId).execute()
                Log.d(TAG, "deleteCalendarDef: $calendarId supprimé")
            }
        }
    }

    // -----------------------------------------------------------------------
    // CRUD — EventType
    // -----------------------------------------------------------------------

    override suspend fun saveEventType(eventType: EventType) {
        withContext(Dispatchers.IO) {
            val calId = getOrFindConfigCalendarId()
                ?: throw IllegalStateException("FamilyPlanner_Config introuvable")

            findEventByTypeAndId(calId, TYPE_EVENT_TYPE_DEF, eventType.typeId)?.let { existingId ->
                calendarService.events().delete(calId, existingId).execute()
            }

            val data = JSONObject().apply {
                put("type",     TYPE_EVENT_TYPE_DEF)
                put("typeId",   eventType.typeId)
                put("label",    eventType.label)
                put("color",    eventType.color)
                put("category", eventType.category.name)
                put("ownerId",  eventType.ownerId)
                put("active",   eventType.active)
            }

            insertConfigEvent(
                calId   = calId,
                fpType  = TYPE_EVENT_TYPE_DEF,
                id      = eventType.typeId,
                summary = "TYPE: ${eventType.label}",
                data    = data
            )
            Log.d(TAG, "saveEventType: ${eventType.label} (${eventType.typeId}) sauvegardé")
        }
    }

    override suspend fun deleteEventType(typeId: String) {
        withContext(Dispatchers.IO) {
            val calId = getOrFindConfigCalendarId() ?: return@withContext
            findEventByTypeAndId(calId, TYPE_EVENT_TYPE_DEF, typeId)?.let { eventId ->
                calendarService.events().delete(calId, eventId).execute()
                Log.d(TAG, "deleteEventType: $typeId supprimé")
            }
        }
    }

    // -----------------------------------------------------------------------
    // CRUD — AclRule
    // -----------------------------------------------------------------------

    override suspend fun saveAclRule(rule: AclRule) {
        withContext(Dispatchers.IO) {
            val calId = getOrFindConfigCalendarId()
                ?: throw IllegalStateException("FamilyPlanner_Config introuvable")

            val compositeId = "${rule.calendarId}:${rule.userId}"
            findEventByTypeAndId(calId, TYPE_ACL_RULE, compositeId)?.let { existingId ->
                calendarService.events().delete(calId, existingId).execute()
            }

            val data = JSONObject().apply {
                put("type",       TYPE_ACL_RULE)
                put("calendarId", rule.calendarId)
                put("userId",     rule.userId)
                put("role",       rule.role.name)
            }

            insertConfigEvent(
                calId   = calId,
                fpType  = TYPE_ACL_RULE,
                id      = compositeId,
                summary = "ACL: ${rule.calendarId}→${rule.userId}",
                data    = data
            )
            Log.d(TAG, "saveAclRule: ${rule.calendarId}→${rule.userId} (${rule.role}) sauvegardé")
        }
    }

    override suspend fun deleteAclRule(calendarId: String, userId: String) {
        withContext(Dispatchers.IO) {
            val calId = getOrFindConfigCalendarId() ?: return@withContext
            val compositeId = "$calendarId:$userId"
            findEventByTypeAndId(calId, TYPE_ACL_RULE, compositeId)?.let { eventId ->
                calendarService.events().delete(calId, eventId).execute()
                Log.d(TAG, "deleteAclRule: $compositeId supprimé")
            }
        }
    }

    // -----------------------------------------------------------------------
    // setConfigCalendarId (injection directe après création)
    // -----------------------------------------------------------------------

    /**
     * Injecte manuellement l'ID Google de FamilyPlanner_Config.
     * Appelé par SetupWizardViewModel après la création de l'agenda.
     */
    override fun setConfigCalendarId(googleCalendarId: String) {
        configCalendarId = googleCalendarId
        Log.d(TAG, "setConfigCalendarId: $googleCalendarId")
    }

    // -----------------------------------------------------------------------
    // Helpers privés
    // -----------------------------------------------------------------------

    /**
     * Retourne l'ID connu ou le recherche dans la CalendarList.
     */
    private suspend fun getOrFindConfigCalendarId(): String? {
        return configCalendarId ?: findConfigCalendarId()?.also {
            configCalendarId = it
        }
    }

    /**
     * Cherche FamilyPlanner_Config dans la CalendarList de l'utilisateur.
     *
     * @return L'ID Google si trouvé, null sinon.
     */
    private suspend fun findConfigCalendarId(): String? {
        return try {
            val response = calendarService.calendarList().list().execute()
            response.items?.firstOrNull { it.summary == CONFIG_CALENDAR_NAME }?.id
        } catch (e: Exception) {
            Log.e(TAG, "findConfigCalendarId: erreur", e)
            null
        }
    }

    /**
     * Cherche l'ID Google d'un événement de configuration par son type et son ID métier.
     *
     * Filtre via privateExtendedProperty pour limiter les résultats.
     *
     * @return L'ID Google de l'événement, ou null si non trouvé.
     */
    private suspend fun findEventByTypeAndId(
        calId: String,
        fpType: String,
        id: String
    ): String? {
        return try {
            val response = calendarService.events().list(calId)
                .setPrivateExtendedProperty(listOf("app=$APP_TAG", "fpType=$fpType", "id=$id"))
                .setShowDeleted(false)
                .execute()

            response.items?.firstOrNull()?.id
        } catch (e: Exception) {
            Log.w(TAG, "findEventByTypeAndId: $fpType/$id introuvable", e)
            null
        }
    }

    /**
     * Insère un événement de configuration dans l'agenda FamilyPlanner_Config.
     *
     * Tous les événements config sont all-day au 01/01/2000 (invisible dans la vue calendrier).
     * Les données JSON sont stockées dans `extendedProperties.private.data`.
     */
    private suspend fun insertConfigEvent(
        calId: String,
        fpType: String,
        id: String,
        summary: String,
        data: JSONObject
    ) {
        val configDate = EventDateTime().apply {
            this.date = DateTime(CONFIG_DATE)
        }

        val event = Event().apply {
            this.summary = summary
            start = configDate
            end   = configDate
            extendedProperties = ExtendedProperties().apply {
                private = mapOf(
                    "app"         to APP_TAG,
                    KEY_FP_TYPE   to fpType,
                    "id"          to id,
                    "data"        to data.toString()
                )
            }
        }

        calendarService.events().insert(calId, event).execute()
    }

    // -----------------------------------------------------------------------
    // Parsers JSON → modèles
    // -----------------------------------------------------------------------

    private fun parseUser(json: JSONObject): com.familyplanner.data.model.AppUser =
        com.familyplanner.data.model.AppUser(
            userId      = json.getString("userId"),
            displayName = json.getString("displayName"),
            googleEmail = json.getString("googleEmail"),
            isAdmin     = json.getBoolean("isAdmin")
        )

    private fun parseCalendar(json: JSONObject): AppCalendar =
        AppCalendar(
            calendarId       = json.getString("calendarId"),
            name             = json.getString("name"),
            color            = json.getString("color"),
            googleCalendarId = json.getString("googleCalendarId"),
            ownerId          = json.getString("ownerId")
        )

    private fun parseEventType(json: JSONObject): EventType =
        EventType(
            typeId   = json.getString("typeId"),
            label    = json.getString("label"),
            color    = json.getString("color"),
            category = EventCategory.valueOf(json.getString("category")),
            ownerId  = json.getString("ownerId"),
            active   = json.getBoolean("active")
        )

    private fun parseAclRule(json: JSONObject): AclRule =
        AclRule(
            calendarId = json.getString("calendarId"),
            userId     = json.getString("userId"),
            role       = AclRole.valueOf(json.getString("role"))
        )
}
