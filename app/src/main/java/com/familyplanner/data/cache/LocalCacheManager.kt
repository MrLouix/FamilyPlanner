package com.familyplanner.data.cache

import android.content.Context
import android.util.Log
import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.model.AppConfig
import com.familyplanner.data.model.AppEvent
import com.familyplanner.data.model.AppUser
import com.familyplanner.data.model.AclRole
import com.familyplanner.data.model.AclRule
import com.familyplanner.data.model.EventCategory
import com.familyplanner.data.model.EventType
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

// ---------------------------------------------------------------------------
// Constantes
// ---------------------------------------------------------------------------

private const val TAG = "LocalCacheManager"

/** Durée de rétention du cache (en jours). Correspond à la spec. */
private const val DEFAULT_RETENTION_DAYS = 30

/** Nom du dossier de cache dans filesDir. */
private const val CACHE_DIR = "familyplanner_cache"

/** Nom du fichier de config en cache. */
private const val CONFIG_FILE = "config.json"

/** Préfixe des fichiers d'événements mensuels (ex. "events_2026_03.json"). */
private const val EVENTS_FILE_PREFIX = "events_"

/** Format du mois utilisé dans les noms de fichiers. */
private val MONTH_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy_MM")

/** Format de date ISO (LocalDate ↔ String). */
private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

// ---------------------------------------------------------------------------
// CacheEntry — Données d'un mois depuis le cache
// ---------------------------------------------------------------------------

/**
 * Résultat d'une lecture de cache pour un mois donné.
 *
 * @param events   Événements du mois mis en cache.
 * @param config   Configuration applicative (users, calendars, types, acl).
 * @param cachedAt Date/heure de mise en cache (epoch ms).
 */
data class CacheEntry(
    val events: List<AppEvent>,
    val config: AppConfig,
    val cachedAt: Long
)

// ---------------------------------------------------------------------------
// LocalCacheManager
// ---------------------------------------------------------------------------

/**
 * Gestion du cache local JSON pour FamilyPlanner.
 *
 * **Fonctionnement :**
 * - Cache basé sur des fichiers JSON dans `filesDir/familyplanner_cache/`.
 * - Pas de Room/SQLite : pur fichier texte JSON, conforme à la contrainte de la spec.
 * - Rétention = [DEFAULT_RETENTION_DAYS] jours (30 par défaut).
 * - Deux types de fichiers :
 *   - `config.json` : AppConfig (users, calendars, eventTypes, aclRules)
 *   - `events_YYYY_MM.json` : événements d'un mois donné + timestamp de cache
 *
 * **Sécurité :**
 * - Fichiers dans filesDir (répertoire privé de l'app, non accessible sans root).
 * - Aucune donnée sensible (tokens, mots de passe) stockée dans le cache.
 *
 * **Utilisation depuis MonthlyCalendarViewModel :**
 * ```kotlin
 * // Mise en cache après un appel API réussi
 * cacheManager.cacheEventsForOffline(yearMonth, events)
 *
 * // Lecture en mode offline (avec config)
 * val entry = cacheManager.getEventsFromCache(yearMonth)
 * if (entry != null) { ... }
 *
 * // Nettoyage des entrées périmées (à appeler périodiquement)
 * cacheManager.evictExpiredEntries()
 * ```
 *
 * @param context  Contexte applicatif injecté via Hilt (@ApplicationContext).
 */
@Singleton
class LocalCacheManager @Inject constructor(
    @ApplicationContext private val context: Context
) {

    // -----------------------------------------------------------------------
    // Répertoire de cache
    // -----------------------------------------------------------------------

    /** Répertoire racine du cache (créé si absent). */
    private val cacheDir: File
        get() = File(context.filesDir, CACHE_DIR).also { it.mkdirs() }

    // -----------------------------------------------------------------------
    // API publique — Événements
    // -----------------------------------------------------------------------

    /**
     * Persiste les événements d'un mois dans le cache local (JSON).
     *
     * Appeler après chaque chargement API réussi pour alimenter le cache offline.
     * Un timestamp `cachedAt` est enregistré pour évaluer la fraîcheur des données.
     *
     * @param yearMonth      Mois concerné.
     * @param events         Événements à mettre en cache.
     * @param retentionDays  Durée de rétention (défaut = 30 jours).
     */
    suspend fun cacheEventsForOffline(
        yearMonth: YearMonth,
        events: List<AppEvent>,
        retentionDays: Int = DEFAULT_RETENTION_DAYS
    ) = withContext(Dispatchers.IO) {
        try {
            val file = eventsFileFor(yearMonth)
            val json = JSONObject().apply {
                put("yearMonth", yearMonth.format(MONTH_FORMATTER))
                put("cachedAt", System.currentTimeMillis())
                put("retentionDays", retentionDays)
                put("events", eventsToJson(events))
            }
            file.writeText(json.toString(2))
            Log.d(TAG, "cacheEventsForOffline: ${events.size} événements mis en cache pour $yearMonth")
        } catch (e: Exception) {
            // Le cache est non critique : on loggue sans faire planter l'app
            Log.e(TAG, "cacheEventsForOffline: échec pour $yearMonth", e)
        }
    }

    /**
     * Lit les événements mis en cache pour un mois donné.
     *
     * Retourne null si :
     * - Le fichier de cache n'existe pas.
     * - Le cache est expiré (> retentionDays jours).
     * - Le fichier est corrompu ou illisible.
     * - Le cache de config est absent.
     *
     * @param yearMonth  Mois dont on veut les données.
     * @return [CacheEntry] si le cache est valide, null sinon.
     */
    suspend fun getEventsFromCache(yearMonth: YearMonth): CacheEntry? =
        withContext(Dispatchers.IO) {
            try {
                val file = eventsFileFor(yearMonth)
                if (!file.exists()) {
                    Log.d(TAG, "getEventsFromCache: pas de cache pour $yearMonth")
                    return@withContext null
                }

                val json = JSONObject(file.readText())
                val cachedAt = json.getLong("cachedAt")
                val retentionDays = json.optInt("retentionDays", DEFAULT_RETENTION_DAYS)

                // Vérification de la fraîcheur
                val ageMs = System.currentTimeMillis() - cachedAt
                val maxAgeMs = retentionDays * 24L * 60L * 60L * 1000L
                if (ageMs > maxAgeMs) {
                    Log.d(TAG, "getEventsFromCache: cache expiré pour $yearMonth (${ageMs / 86400_000}j > $retentionDays j)")
                    file.delete()
                    return@withContext null
                }

                // Chargement de la config en cache (obligatoire)
                val config = loadCachedConfig() ?: run {
                    Log.w(TAG, "getEventsFromCache: config absente du cache")
                    return@withContext null
                }

                val events = eventsFromJson(json.getJSONArray("events"))
                Log.d(TAG, "getEventsFromCache: ${events.size} événements restaurés pour $yearMonth (âge: ${ageMs / 60_000} min)")

                CacheEntry(
                    events   = events,
                    config   = config,
                    cachedAt = cachedAt
                )
            } catch (e: Exception) {
                Log.e(TAG, "getEventsFromCache: erreur de lecture pour $yearMonth", e)
                null
            }
        }

    // -----------------------------------------------------------------------
    // API publique — Configuration
    // -----------------------------------------------------------------------

    /**
     * Persiste l'[AppConfig] complète dans le cache local (JSON).
     *
     * La config est partagée entre tous les mois (1 seul fichier `config.json`).
     * Elle est lue lors de chaque [getEventsFromCache] en mode offline.
     *
     * @param config  Configuration applicative à mettre en cache.
     */
    suspend fun cacheConfig(config: AppConfig) = withContext(Dispatchers.IO) {
        try {
            val file = File(cacheDir, CONFIG_FILE)
            val json = configToJson(config)
            file.writeText(json.toString(2))
            Log.d(TAG, "cacheConfig: config mise en cache (${config.users.size} users, ${config.calendars.size} cals)")
        } catch (e: Exception) {
            Log.e(TAG, "cacheConfig: échec de la mise en cache", e)
        }
    }

    /**
     * Lit la configuration depuis le cache local.
     *
     * @return [AppConfig] si le cache existe et est valide, null sinon.
     */
    suspend fun loadCachedConfig(): AppConfig? = withContext(Dispatchers.IO) {
        try {
            val file = File(cacheDir, CONFIG_FILE)
            if (!file.exists()) return@withContext null
            configFromJson(JSONObject(file.readText()))
        } catch (e: Exception) {
            Log.e(TAG, "loadCachedConfig: erreur de lecture", e)
            null
        }
    }

    // -----------------------------------------------------------------------
    // API publique — Éviction du cache
    // -----------------------------------------------------------------------

    /**
     * Supprime tous les fichiers d'événements mensuels expirés (> retentionDays jours).
     *
     * À appeler périodiquement (ex. au démarrage de l'app) pour ne pas saturer le stockage.
     */
    suspend fun evictExpiredEntries() = withContext(Dispatchers.IO) {
        try {
            val now = System.currentTimeMillis()
            var deleted = 0

            cacheDir.listFiles { file ->
                file.name.startsWith(EVENTS_FILE_PREFIX) && file.name.endsWith(".json")
            }?.forEach { file ->
                try {
                    val json = JSONObject(file.readText())
                    val cachedAt = json.getLong("cachedAt")
                    val retentionDays = json.optInt("retentionDays", DEFAULT_RETENTION_DAYS)
                    val maxAgeMs = retentionDays * 24L * 60L * 60L * 1000L

                    if (now - cachedAt > maxAgeMs) {
                        file.delete()
                        deleted++
                        Log.d(TAG, "evictExpiredEntries: supprimé ${file.name}")
                    }
                } catch (e: Exception) {
                    // Fichier corrompu : le supprimer aussi
                    file.delete()
                    deleted++
                    Log.w(TAG, "evictExpiredEntries: fichier corrompu supprimé ${file.name}")
                }
            }

            Log.d(TAG, "evictExpiredEntries: $deleted fichier(s) supprimé(s)")
        } catch (e: Exception) {
            Log.e(TAG, "evictExpiredEntries: erreur", e)
        }
    }

    /**
     * Supprime TOUT le cache local (événements + config).
     *
     * À utiliser lors de la déconnexion de l'utilisateur pour éviter les fuites de données.
     */
    suspend fun clearAll() = withContext(Dispatchers.IO) {
        try {
            cacheDir.listFiles()?.forEach { it.delete() }
            Log.d(TAG, "clearAll: cache entièrement vidé")
        } catch (e: Exception) {
            Log.e(TAG, "clearAll: erreur lors du nettoyage", e)
        }
    }

    /**
     * Invalide le cache d'un mois spécifique (ex. après une écriture/modification).
     *
     * @param yearMonth  Mois dont on veut invalider le cache.
     */
    suspend fun invalidateMonth(yearMonth: YearMonth) = withContext(Dispatchers.IO) {
        try {
            val file = eventsFileFor(yearMonth)
            if (file.delete()) {
                Log.d(TAG, "invalidateMonth: cache $yearMonth invalidé")
            }
        } catch (e: Exception) {
            Log.e(TAG, "invalidateMonth: erreur pour $yearMonth", e)
        }
    }

    // -----------------------------------------------------------------------
    // Helpers — Noms de fichiers
    // -----------------------------------------------------------------------

    /** Retourne le fichier JSON pour un mois donné (ex. "events_2026_03.json"). */
    private fun eventsFileFor(yearMonth: YearMonth): File =
        File(cacheDir, "$EVENTS_FILE_PREFIX${yearMonth.format(MONTH_FORMATTER)}.json")

    // -----------------------------------------------------------------------
    // Sérialisation JSON — AppEvent
    // -----------------------------------------------------------------------

    /** Convertit une liste d'[AppEvent] en [JSONArray]. */
    private fun eventsToJson(events: List<AppEvent>): JSONArray {
        return JSONArray().also { array ->
            events.forEach { event ->
                array.put(JSONObject().apply {
                    put("googleEventId", event.googleEventId)
                    put("calendarId",    event.calendarId)
                    put("typeId",        event.typeId)
                    put("date",          event.date.format(DATE_FORMATTER))
                    put("createdBy",     event.createdBy)
                    put("note",          event.note)
                })
            }
        }
    }

    /** Convertit un [JSONArray] en liste d'[AppEvent]. Ignore les entrées malformées. */
    private fun eventsFromJson(array: JSONArray): List<AppEvent> {
        val events = mutableListOf<AppEvent>()
        for (i in 0 until array.length()) {
            try {
                val obj = array.getJSONObject(i)
                events.add(
                    AppEvent(
                        googleEventId = obj.getString("googleEventId"),
                        calendarId    = obj.getString("calendarId"),
                        typeId        = obj.getString("typeId"),
                        date          = LocalDate.parse(obj.getString("date"), DATE_FORMATTER),
                        createdBy     = obj.optString("createdBy", ""),
                        note          = obj.optString("note", "")
                    )
                )
            } catch (e: Exception) {
                Log.w(TAG, "eventsFromJson: entrée malformée ignorée à l'index $i", e)
            }
        }
        return events
    }

    // -----------------------------------------------------------------------
    // Sérialisation JSON — AppConfig
    // -----------------------------------------------------------------------

    /** Convertit un [AppConfig] complet en [JSONObject]. */
    private fun configToJson(config: AppConfig): JSONObject {
        return JSONObject().apply {
            put("cachedAt", System.currentTimeMillis())

            // Users
            put("users", JSONArray().also { arr ->
                config.users.forEach { user ->
                    arr.put(JSONObject().apply {
                        put("userId",      user.userId)
                        put("displayName", user.displayName)
                        put("googleEmail", user.googleEmail)
                        put("isAdmin",     user.isAdmin)
                    })
                }
            })

            // Calendars
            put("calendars", JSONArray().also { arr ->
                config.calendars.forEach { cal ->
                    arr.put(JSONObject().apply {
                        put("calendarId",       cal.calendarId)
                        put("name",             cal.name)
                        put("color",            cal.color)
                        put("googleCalendarId", cal.googleCalendarId)
                        put("ownerId",          cal.ownerId)
                    })
                }
            })

            // Event types
            put("eventTypes", JSONArray().also { arr ->
                config.eventTypes.forEach { et ->
                    arr.put(JSONObject().apply {
                        put("typeId",   et.typeId)
                        put("label",    et.label)
                        put("color",    et.color)
                        put("category", et.category.name)
                        put("ownerId",  et.ownerId)
                        put("active",   et.active)
                    })
                }
            })

            // ACL rules
            put("aclRules", JSONArray().also { arr ->
                config.aclRules.forEach { rule ->
                    arr.put(JSONObject().apply {
                        put("calendarId", rule.calendarId)
                        put("userId",     rule.userId)
                        put("role",       rule.role.name)
                    })
                }
            })
        }
    }

    /** Reconstruit un [AppConfig] depuis un [JSONObject]. Peut retourner null si malformé. */
    private fun configFromJson(json: JSONObject): AppConfig? {
        return try {
            // Users
            val users = mutableListOf<AppUser>()
            val usersArr = json.getJSONArray("users")
            for (i in 0 until usersArr.length()) {
                val obj = usersArr.getJSONObject(i)
                users.add(
                    AppUser(
                        userId      = obj.getString("userId"),
                        displayName = obj.getString("displayName"),
                        googleEmail = obj.getString("googleEmail"),
                        isAdmin     = obj.getBoolean("isAdmin")
                    )
                )
            }

            // Calendars
            val calendars = mutableListOf<AppCalendar>()
            val calsArr = json.getJSONArray("calendars")
            for (i in 0 until calsArr.length()) {
                val obj = calsArr.getJSONObject(i)
                calendars.add(
                    AppCalendar(
                        calendarId       = obj.getString("calendarId"),
                        name             = obj.getString("name"),
                        color            = obj.getString("color"),
                        googleCalendarId = obj.getString("googleCalendarId"),
                        ownerId          = obj.getString("ownerId")
                    )
                )
            }

            // Event types
            val eventTypes = mutableListOf<EventType>()
            val typesArr = json.getJSONArray("eventTypes")
            for (i in 0 until typesArr.length()) {
                val obj = typesArr.getJSONObject(i)
                eventTypes.add(
                    EventType(
                        typeId   = obj.getString("typeId"),
                        label    = obj.getString("label"),
                        color    = obj.getString("color"),
                        category = EventCategory.valueOf(obj.getString("category")),
                        ownerId  = obj.getString("ownerId"),
                        active   = obj.getBoolean("active")
                    )
                )
            }

            // ACL rules
            val aclRules = mutableListOf<AclRule>()
            val aclArr = json.getJSONArray("aclRules")
            for (i in 0 until aclArr.length()) {
                val obj = aclArr.getJSONObject(i)
                aclRules.add(
                    AclRule(
                        calendarId = obj.getString("calendarId"),
                        userId     = obj.getString("userId"),
                        role       = AclRole.valueOf(obj.getString("role"))
                    )
                )
            }

            AppConfig(
                users      = users,
                calendars  = calendars,
                eventTypes = eventTypes,
                aclRules   = aclRules
            )
        } catch (e: Exception) {
            Log.e(TAG, "configFromJson: données corrompues", e)
            null
        }
    }
}
