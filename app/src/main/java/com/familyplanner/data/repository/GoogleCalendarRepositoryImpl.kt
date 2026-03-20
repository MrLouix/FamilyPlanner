package com.familyplanner.data.repository

import android.util.Log
import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.model.AppEvent
import com.google.api.client.googleapis.json.GoogleJsonResponseException
import com.google.api.client.util.DateTime
import com.google.api.services.calendar.Calendar
import com.google.api.services.calendar.model.AclRule
import com.google.api.services.calendar.model.AclRuleScope
import com.google.api.services.calendar.model.Event
import com.google.api.services.calendar.model.Event.ExtendedProperties
import com.google.api.services.calendar.model.EventDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

// ---------------------------------------------------------------------------
// Constantes
// ---------------------------------------------------------------------------

private const val TAG = "GoogleCalendarRepo"

/** Tag utilisé dans extendedProperties.private pour identifier nos événements. */
private const val APP_TAG = "familyplanner"

/** Format de date ISO pour les événements all-day (yyyy-MM-dd). */
private val DATE_FORMATTER: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

/** Code HTTP : token expiré ou révoqué. */
private const val HTTP_401 = 401

/** Code HTTP : quota API dépassé (rate limit). */
private const val HTTP_429 = 429

/** Nombre maximum de tentatives sur erreur 429. */
private const val MAX_RETRIES = 3

/** Délai de base pour le backoff exponentiel (en ms). Doublé à chaque tentative. */
private const val BASE_RETRY_DELAY_MS = 1000L

// ---------------------------------------------------------------------------
// Interface TokenRefreshCallback
// ---------------------------------------------------------------------------

/**
 * Contrat pour le rafraîchissement silencieux du token OAuth2.
 *
 * Implémentée dans AuthViewModel/AuthManager.
 * Retourne le nouveau token si le refresh réussit, null sinon.
 */
interface TokenRefreshCallback {
    /**
     * Tente un refresh silencieux du token Google OAuth2.
     * @return Le nouveau access token, ou null si le refresh a échoué.
     */
    suspend fun refreshToken(): String?
}

// ---------------------------------------------------------------------------
// GoogleCalendarRepositoryImpl
// ---------------------------------------------------------------------------

/**
 * Implémentation de [GoogleCalendarRepository] via l'API Google Calendar REST v3.
 *
 * Gestion des erreurs :
 * - **HTTP 401 Unauthorized** : tentative de refresh silencieux du token via
 *   [TokenRefreshCallback], puis 1 retry. Si le refresh échoue, l'exception est propagée.
 * - **HTTP 429 Too Many Requests** : backoff exponentiel (1s → 2s → 4s), jusqu'à
 *   [MAX_RETRIES] tentatives. Si le quota reste dépassé, l'exception est propagée.
 *
 * Tous les événements créés sont des événements de journée entière (all-day).
 * Les métadonnées applicatives sont stockées dans `extendedProperties.private`.
 *
 * @param calendarService   Client Google Calendar API injecté via Hilt/AppModule.
 * @param tokenCallback     Callback pour le refresh silencieux du token OAuth2.
 */
@Singleton
class GoogleCalendarRepositoryImpl @Inject constructor(
    private val calendarService: Calendar,
    private val tokenCallback: TokenRefreshCallback
) : GoogleCalendarRepository {

    // -----------------------------------------------------------------------
    // listCalendars
    // -----------------------------------------------------------------------

    /**
     * Liste les agendas Google auxquels l'utilisateur a accès en écriture ou plus.
     *
     * Note : ne retourne que les entrées de la calendarList de l'utilisateur courant.
     * La correspondance AppCalendar ↔ CALENDAR_DEF se fait dans ConfigRepository.
     */
    override suspend fun listCalendars(): List<AppCalendar> = withContext(Dispatchers.IO) {
        executeWithRetry {
            val response = calendarService.calendarList().list()
                .setMinAccessRole("writer")
                .execute()

            response.items?.map { entry ->
                AppCalendar(
                    calendarId   = "",                          // Rempli par ConfigRepository (CALENDAR_DEF)
                    name         = entry.summary ?: "",
                    color        = entry.backgroundColor ?: "#4285F4",
                    googleCalendarId = entry.id,
                    ownerId      = ""                           // Rempli par ConfigRepository
                )
            } ?: emptyList()
        }
    }

    // -----------------------------------------------------------------------
    // createCalendar
    // -----------------------------------------------------------------------

    /**
     * Crée un nouvel agenda Google et lui applique la couleur souhaitée.
     *
     * Le [AppCalendar.calendarId] est un UUID interne généré ici.
     * [AppCalendar.ownerId] devra être mis à jour par ConfigRepository après la création.
     *
     * @param name  Nom affiché de l'agenda.
     * @param color Couleur hex souhaitée (ex. "#4285F4").
     */
    override suspend fun createCalendar(name: String, color: String): AppCalendar =
        withContext(Dispatchers.IO) {
            executeWithRetry {
                // 1. Création de l'agenda
                val newCalendar = com.google.api.services.calendar.model.Calendar().apply {
                    summary = name
                }
                val created = calendarService.calendars().insert(newCalendar).execute()

                // 2. Application de la couleur via calendarList patch (colorRgbFormat)
                try {
                    val colorPatch = com.google.api.services.calendar.model.CalendarListEntry().apply {
                        backgroundColor = color
                        foregroundColor = "#ffffff"
                    }
                    calendarService.calendarList()
                        .patch(created.id, colorPatch)
                        .setColorRgbFormat(true)
                        .execute()
                } catch (e: Exception) {
                    // La couleur est cosmétique : on loggue sans bloquer
                    Log.w(TAG, "createCalendar: impossible d'appliquer la couleur pour ${created.id}", e)
                }

                AppCalendar(
                    calendarId       = UUID.randomUUID().toString(),
                    name             = name,
                    color            = color,
                    googleCalendarId = created.id,
                    ownerId          = "" // À compléter par ConfigRepository
                )
            }
        }

    // -----------------------------------------------------------------------
    // renameCalendar
    // -----------------------------------------------------------------------

    /**
     * Renomme l'agenda Google identifié par [calendarId] (googleCalendarId ici).
     *
     * @param calendarId  L'ID Google de l'agenda (ex. "xxx@group.calendar.google.com").
     * @param newName     Nouveau nom affiché.
     */
    override suspend fun renameCalendar(calendarId: String, newName: String) =
        withContext(Dispatchers.IO) {
            executeWithRetry {
                val patch = com.google.api.services.calendar.model.Calendar().apply {
                    summary = newName
                }
                calendarService.calendars().patch(calendarId, patch).execute()
                Unit
            }
        }

    // -----------------------------------------------------------------------
    // deleteCalendar
    // -----------------------------------------------------------------------

    /**
     * Supprime définitivement l'agenda Google (et tous ses événements).
     *
     * ⚠ Action irréversible — l'UI doit demander confirmation avant d'appeler cette méthode.
     *
     * @param calendarId  L'ID Google de l'agenda à supprimer.
     */
    override suspend fun deleteCalendar(calendarId: String) =
        withContext(Dispatchers.IO) {
            executeWithRetry {
                calendarService.calendars().delete(calendarId).execute()
                Unit
            }
        }

    // -----------------------------------------------------------------------
    // getEvents
    // -----------------------------------------------------------------------

    /**
     * Récupère les événements FamilyPlanner d'un agenda entre [startDate] et [endDate] inclus.
     *
     * Filtre uniquement les événements portant `app=familyplanner` dans
     * `extendedProperties.private`, pour ignorer les événements Google tiers.
     *
     * @param googleCalendarId  ID Google de l'agenda source.
     * @param startDate         Premier jour de la plage (inclus).
     * @param endDate           Dernier jour de la plage (inclus).
     * @return Liste des [AppEvent] trouvés (peut être vide).
     */
    override suspend fun getEvents(
        googleCalendarId: String,
        startDate: LocalDate,
        endDate: LocalDate
    ): List<AppEvent> = withContext(Dispatchers.IO) {
        executeWithRetry {
            // L'API attend timeMin/timeMax en RFC3339. Pour des all-day events,
            // on utilise minuit UTC du premier et du jour SUIVANT la fin.
            val timeMin = DateTime("${startDate.format(DATE_FORMATTER)}T00:00:00Z")
            val timeMax = DateTime("${endDate.plusDays(1).format(DATE_FORMATTER)}T00:00:00Z")

            val response = calendarService.events().list(googleCalendarId)
                .setTimeMin(timeMin)
                .setTimeMax(timeMax)
                .setSingleEvents(true)  // Développer les événements récurrents
                .setPrivateExtendedProperty(listOf("app=$APP_TAG"))
                .execute()

            response.items?.mapNotNull { event ->
                parseEventToAppEvent(event)
            } ?: emptyList()
        }
    }

    // -----------------------------------------------------------------------
    // createEvent
    // -----------------------------------------------------------------------

    /**
     * Crée un événement all-day dans un agenda Google avec les métadonnées FamilyPlanner.
     *
     * Données stockées dans `extendedProperties.private` :
     * - `app`        = "familyplanner" (tag applicatif)
     * - `calendarId` = UUID interne du calendrier applicatif
     * - `typeId`     = UUID du type de journée
     * - `createdBy`  = UUID de l'utilisateur créateur
     * - `note`       = texte libre (peut être vide)
     *
     * Le titre Google est le [typeId]. Il est recommandé d'appeler [updateEvent] avec
     * le label du type si la lisibilité dans Google Calendar natif est importante.
     *
     * La note est également copiée dans `description` pour une lecture directe
     * depuis Google Calendar natif.
     *
     * @param googleCalendarId  ID Google de l'agenda cible.
     * @param date              Date de l'événement (journée entière).
     * @param typeId            UUID du type de journée.
     * @param calendarId        UUID interne du calendrier applicatif.
     * @param userId            UUID de l'utilisateur créateur.
     * @param note              Note libre (vide par défaut).
     * @return [AppEvent] représentant l'événement créé.
     */
    override suspend fun createEvent(
        googleCalendarId: String,
        date: LocalDate,
        typeId: String,
        calendarId: String,
        userId: String,
        note: String
    ): AppEvent = withContext(Dispatchers.IO) {
        executeWithRetry {
            val dateStr = date.format(DATE_FORMATTER)

            // Événement all-day : utiliser EventDateTime.date (pas dateTime)
            val allDayDate = EventDateTime().apply {
                this.date = DateTime(dateStr)
            }

            val event = Event().apply {
                // Titre = typeId (le label du type devra être mis à jour en amont si besoin)
                summary = typeId
                // La note est aussi en description pour lisibilité dans Google Calendar natif
                description = note.ifEmpty { null }
                start = allDayDate
                end   = allDayDate

                // Métadonnées FamilyPlanner dans extendedProperties.private
                extendedProperties = ExtendedProperties().apply {
                    private = mapOf(
                        "app"        to APP_TAG,
                        "calendarId" to calendarId,
                        "typeId"     to typeId,
                        "createdBy"  to userId,
                        "note"       to note
                    )
                }
            }

            val created = calendarService.events()
                .insert(googleCalendarId, event)
                .execute()

            Log.d(TAG, "createEvent: créé ${created.id} pour $date (typeId=$typeId)")

            AppEvent(
                googleEventId = created.id,
                calendarId    = calendarId,
                typeId        = typeId,
                date          = date,
                createdBy     = userId,
                note          = note
            )
        }
    }

    // -----------------------------------------------------------------------
    // updateEvent
    // -----------------------------------------------------------------------

    /**
     * Met à jour un événement existant : type de journée et/ou note.
     *
     * Utilise un patch via `events.update()` (lecture + modification + réécriture)
     * pour préserver les champs non modifiés.
     *
     * La note est synchronisée dans `extendedProperties.private.note` ET dans
     * `description` (lisibilité dans Google Calendar natif).
     *
     * @param googleEventId     ID Google de l'événement à modifier.
     * @param googleCalendarId  ID Google de l'agenda contenant l'événement.
     * @param newTypeId         Nouveau typeId (null = pas de changement).
     * @param newNote           Nouvelle note (null = pas de changement).
     */
    override suspend fun updateEvent(
        googleEventId: String,
        googleCalendarId: String,
        newTypeId: String?,
        newNote: String?
    ) = withContext(Dispatchers.IO) {
        executeWithRetry {
            // 1. Lecture de l'événement existant (pour préserver les autres champs)
            val existing = calendarService.events()
                .get(googleCalendarId, googleEventId)
                .execute()

            // 2. Récupération des extendedProperties actuelles (mutable copy)
            val currentPrivate: MutableMap<String, String> =
                existing.extendedProperties?.private?.toMutableMap() ?: mutableMapOf()

            // 3. Application des modifications demandées
            newTypeId?.let { id ->
                currentPrivate["typeId"] = id
                existing.summary = id  // Mise à jour du titre Google aussi
            }
            newNote?.let { note ->
                currentPrivate["note"] = note
                existing.description = note.ifEmpty { null }
            }

            // 4. Réécriture des extendedProperties
            existing.extendedProperties = ExtendedProperties().apply {
                private = currentPrivate
            }

            calendarService.events()
                .update(googleCalendarId, googleEventId, existing)
                .execute()

            Log.d(TAG, "updateEvent: mis à jour $googleEventId (typeId=$newTypeId, note=${newNote?.take(20)})")
            Unit
        }
    }

    // -----------------------------------------------------------------------
    // deleteEvent
    // -----------------------------------------------------------------------

    /**
     * Supprime un événement de l'agenda Google.
     *
     * @param googleEventId     ID Google de l'événement à supprimer.
     * @param googleCalendarId  ID Google de l'agenda contenant l'événement.
     */
    override suspend fun deleteEvent(googleEventId: String, googleCalendarId: String) =
        withContext(Dispatchers.IO) {
            executeWithRetry {
                calendarService.events()
                    .delete(googleCalendarId, googleEventId)
                    .execute()

                Log.d(TAG, "deleteEvent: supprimé $googleEventId de $googleCalendarId")
                Unit
            }
        }

    // -----------------------------------------------------------------------
    // findEventsByTypeId
    // -----------------------------------------------------------------------

    /**
     * Cherche tous les événements d'un type donné dans une liste d'agendas.
     *
     * Utilisé notamment avant de supprimer un type de journée pour compter et
     * supprimer ses occurrences (BatchOperationsRepository).
     *
     * @param googleCalendarIds  Liste des IDs Google des agendas à parcourir.
     * @param typeId             UUID du type de journée recherché.
     * @return Liste agrégée de tous les [AppEvent] correspondants.
     */
    override suspend fun findEventsByTypeId(
        googleCalendarIds: List<String>,
        typeId: String
    ): List<AppEvent> = withContext(Dispatchers.IO) {
        val allEvents = mutableListOf<AppEvent>()

        for (calId in googleCalendarIds) {
            // Filtre via privateExtendedProperty (app= ET typeId=)
            val events = executeWithRetry {
                calendarService.events().list(calId)
                    .setPrivateExtendedProperty(listOf("app=$APP_TAG", "typeId=$typeId"))
                    .setSingleEvents(true)
                    .execute()
                    .items
                    ?.mapNotNull { parseEventToAppEvent(it) }
                    ?: emptyList()
            }
            allEvents.addAll(events)
        }

        Log.d(TAG, "findEventsByTypeId: trouvé ${allEvents.size} événements pour typeId=$typeId")
        allEvents
    }

    // -----------------------------------------------------------------------
    // setAcl / removeAcl
    // -----------------------------------------------------------------------

    /**
     * Partage un agenda Google avec un utilisateur (ou met à jour ses droits).
     *
     * @param googleCalendarId  ID Google de l'agenda.
     * @param googleEmail       Email Google de l'utilisateur à partager.
     * @param role              Rôle Google : "reader", "writer" ou "owner".
     */
    override suspend fun setAcl(
        googleCalendarId: String,
        googleEmail: String,
        role: String
    ) = withContext(Dispatchers.IO) {
        executeWithRetry {
            val aclRule = AclRule().apply {
                this.role = role
                scope = AclRuleScope().apply {
                    type  = "user"
                    value = googleEmail
                }
            }
            calendarService.acl().insert(googleCalendarId, aclRule).execute()
            Log.d(TAG, "setAcl: $googleEmail → $role sur $googleCalendarId")
            Unit
        }
    }

    /**
     * Révoque le partage d'un agenda pour un utilisateur.
     *
     * @param googleCalendarId  ID Google de l'agenda.
     * @param googleEmail       Email Google de l'utilisateur à retirer.
     */
    override suspend fun removeAcl(googleCalendarId: String, googleEmail: String) =
        withContext(Dispatchers.IO) {
            executeWithRetry {
                // Format du ruleId Google ACL : "user:email@example.com"
                val ruleId = "user:$googleEmail"
                calendarService.acl().delete(googleCalendarId, ruleId).execute()
                Log.d(TAG, "removeAcl: $googleEmail révoqué de $googleCalendarId")
                Unit
            }
        }

    // -----------------------------------------------------------------------
    // Parsing helper — Event Google → AppEvent
    // -----------------------------------------------------------------------

    /**
     * Convertit un événement Google Calendar en [AppEvent].
     *
     * Retourne null si l'événement ne porte pas le tag `app=familyplanner`
     * ou si les champs obligatoires sont absents.
     */
    private fun parseEventToAppEvent(event: Event): AppEvent? {
        val privateProps = event.extendedProperties?.private
        if (privateProps == null || privateProps["app"] != APP_TAG) return null

        val calendarId = privateProps["calendarId"] ?: run {
            Log.w(TAG, "parseEventToAppEvent: calendarId manquant pour ${event.id}")
            return null
        }
        val typeId = privateProps["typeId"] ?: run {
            Log.w(TAG, "parseEventToAppEvent: typeId manquant pour ${event.id}")
            return null
        }
        val createdBy = privateProps["createdBy"] ?: ""
        val note      = privateProps["note"] ?: ""

        // Les événements all-day utilisent event.start.date (pas dateTime)
        val rawDate = event.start?.date?.toString()
            ?: event.start?.dateTime?.toString()
            ?: run {
                Log.w(TAG, "parseEventToAppEvent: date absente pour ${event.id}")
                return null
            }

        val date = try {
            // Prend les 10 premiers caractères (format "yyyy-MM-dd")
            LocalDate.parse(rawDate.take(10), DATE_FORMATTER)
        } catch (e: Exception) {
            Log.w(TAG, "parseEventToAppEvent: impossible de parser la date '$rawDate'", e)
            return null
        }

        return AppEvent(
            googleEventId = event.id,
            calendarId    = calendarId,
            typeId        = typeId,
            date          = date,
            createdBy     = createdBy,
            note          = note
        )
    }

    // -----------------------------------------------------------------------
    // executeWithRetry — Gestion HTTP 401 / 429
    // -----------------------------------------------------------------------

    /**
     * Exécute un bloc d'appel API avec gestion automatique des erreurs HTTP.
     *
     * **HTTP 401 Unauthorized** :
     * - Tentative de refresh silencieux du token via [TokenRefreshCallback.refreshToken].
     * - 1 seul retry après refresh. Si le refresh échoue (null), l'exception est propagée.
     *
     * **HTTP 429 Too Many Requests** :
     * - Backoff exponentiel : délai = [BASE_RETRY_DELAY_MS] × 2^attempt
     *   → 1 000 ms, 2 000 ms, 4 000 ms.
     * - Maximum [MAX_RETRIES] tentatives. Au-delà, exception propagée.
     *
     * **Autres erreurs** : propagées immédiatement sans retry.
     *
     * @param attempt  Numéro de la tentative courante (0 = premier appel).
     * @param block    Lambda suspendante encapsulant l'appel API.
     * @return Résultat de type [T] si l'appel réussit.
     */
    private suspend fun <T> executeWithRetry(
        attempt: Int = 0,
        block: suspend () -> T
    ): T {
        return try {
            block()
        } catch (e: GoogleJsonResponseException) {
            when (e.statusCode) {

                // --- HTTP 401 Unauthorized : token expiré ---
                HTTP_401 -> {
                    if (attempt < 1) {
                        Log.d(TAG, "HTTP 401 - tentative de refresh silencieux du token")
                        val newToken = tokenCallback.refreshToken()
                        if (newToken != null) {
                            Log.d(TAG, "Token rafraîchi avec succès, retry de la requête")
                            // Note : le calendarService doit utiliser le nouveau token.
                            // Cela suppose que TokenRefreshCallback met à jour le credential
                            // utilisé par le GoogleApiClient injecté dans calendarService.
                            executeWithRetry(attempt + 1, block)
                        } else {
                            Log.e(TAG, "Refresh du token échoué, propagation HTTP 401")
                            throw e
                        }
                    } else {
                        // Déjà tenté un refresh, ne pas boucler
                        Log.e(TAG, "HTTP 401 persistant après refresh - propagation")
                        throw e
                    }
                }

                // --- HTTP 429 Too Many Requests : quota API dépassé ---
                HTTP_429 -> {
                    if (attempt < MAX_RETRIES) {
                        // Backoff exponentiel : 1s, 2s, 4s
                        val delayMs = BASE_RETRY_DELAY_MS * (1L shl attempt)
                        Log.d(
                            TAG,
                            "HTTP 429 - attente ${delayMs}ms avant retry ${attempt + 1}/$MAX_RETRIES"
                        )
                        delay(delayMs)
                        executeWithRetry(attempt + 1, block)
                    } else {
                        Log.e(TAG, "HTTP 429 - quota toujours dépassé après $MAX_RETRIES tentatives")
                        throw e
                    }
                }

                // --- Autres erreurs HTTP : propagation immédiate ---
                else -> {
                    Log.e(TAG, "Erreur HTTP ${e.statusCode} : ${e.message}")
                    throw e
                }
            }
        }
    }
}
