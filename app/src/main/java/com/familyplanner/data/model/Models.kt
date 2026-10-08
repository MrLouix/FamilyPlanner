@file:UseSerializers(LocalDateSerializer::class, InstantSerializer::class)

package com.familyplanner.data.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.Instant
import java.time.LocalDate

// Modèles de la spécification v3 (§5). Les champs ajoutés par rapport à la spec sont signalés.

/** Session de l'utilisateur connecté : calculée au démarrage, jamais stockée dans Google. */
@Serializable
data class Session(
    val user: AppUser,
    val isAdmin: Boolean,                       // owner de l'agenda de configuration
    val access: Map<String, CalendarRole>       // googleCalendarId → droit effectif
) {
    fun roleOf(googleCalendarId: String): CalendarRole? = access[googleCalendarId]
    fun canWrite(googleCalendarId: String): Boolean =
        access[googleCalendarId]?.let { it >= CalendarRole.WRITER } == true
}

/** Reflet de `calendarList.accessRole`. L'ordre des valeurs est l'ordre des droits. */
@Serializable
enum class CalendarRole {
    READER, WRITER, OWNER;

    companion object {
        /** `freeBusyReader` ne permet pas de lire les saisies : il est traité comme « aucun accès ». */
        fun fromGoogle(accessRole: String?): CalendarRole? = when (accessRole) {
            "owner" -> OWNER
            "writer" -> WRITER
            "reader" -> READER
            else -> null
        }
    }

    fun toGoogle(): String = name.lowercase()
}

@Serializable
data class ConfigMeta(
    val familyName: String,
    val holidaysCalId: String,
    val publicHolidaysCalId: String?,
    val setupCompleted: Boolean,
    val schemaVersion: Int = 1,
    /** Zone de vacances scolaires (« A », « B », « C ») ou `null` : aucune importée. */
    val schoolZone: String? = null
)

@Serializable
data class AppUser(
    val userId: String,           // UUID immuable
    val displayName: String,      // Prénom affiché
    val googleEmail: String       // En minuscules ; sert à faire le lien avec le compte connecté
)

@Serializable
data class AppCalendar(
    val googleCalendarId: String, // Identifiant immuable (fourni par Google)
    val name: String,             // Nom affiché, recopié dans le titre de l'agenda Google
    val color: String             // Couleur hexadécimale, commune à tous les membres
)

@Serializable
data class EventType(
    val typeId: String,           // UUID immuable
    val label: String,
    /** Couleur d'un type générique. Pour un type propre à un calendrier, voir [shade]. */
    val color: String,
    val active: Boolean,          // false = archivé
    /** Code de 1 ou 2 caractères (lettre, chiffre, symbole ou emoji) affiché dans la bande. */
    val code: String = "",
    /** `null` : type générique, commun à tous les calendriers. Sinon, propre à ce calendrier. */
    val calendarId: String? = null,
    /** Nuance de la couleur du calendrier (indice dans [TypeColors.shades]), pour un type propre. */
    val shade: Int? = null
) {
    val isGeneric: Boolean get() = calendarId == null

    /** Code affiché : celui saisi, sinon les deux premières lettres du libellé (types anciens). */
    val displayCode: String get() = code.ifBlank { label.take(2) }

    fun appliesTo(googleCalendarId: String): Boolean = calendarId == null || calendarId == googleCalendarId
}

/** Saisie du jour. */
@Serializable
data class AppEvent(
    val googleEventId: String,
    val googleCalendarId: String,
    val date: LocalDate,          // Lue dans start.date
    val typeId: String,
    val note: String = "",        // Lue dans description
    val updatedBy: String?,       // userId de l'auteur de la dernière modification
    val updatedAt: Instant,       // Champ Google « updated »
    val etag: String,             // Pour If-Match
    val hasDuplicates: Boolean = false,
    /** Ajout : ID des saisies en double pour la même date, supprimées au prochain enregistrement. */
    val duplicateIds: List<String> = emptyList()
)

@Serializable
data class Holiday(
    val label: String,
    val start: LocalDate,
    val endInclusive: LocalDate,
    val source: HolidaySource,
    /** Ajout : ID Google de l'événement, nécessaire pour modifier un congé collectif. */
    val googleEventId: String? = null,
    /** Zone, pour les vacances scolaires importées. */
    val zone: String? = null
) {
    fun covers(date: LocalDate): Boolean = !date.isBefore(start) && !date.isAfter(endInclusive)
}

@Serializable
enum class HolidaySource {
    PUBLIC,
    COLLECTIVE,
    /** Vacances scolaires de la zone choisie : signalées, mais ce ne sont pas des jours chômés. */
    SCHOOL
}

@Serializable
data class AppConfig(
    val configCalendarId: String,
    val meta: ConfigMeta,
    val users: List<AppUser>,
    val calendars: List<AppCalendar>,
    val eventTypes: List<EventType>
) {
    fun userByEmail(email: String): AppUser? = users.firstOrNull { it.googleEmail == email.lowercase() }
    fun userById(userId: String?): AppUser? = users.firstOrNull { it.userId == userId }
    fun typeById(typeId: String): EventType? = eventTypes.firstOrNull { it.typeId == typeId }

    fun calendarById(googleCalendarId: String?): AppCalendar? = calendars.firstOrNull { it.googleCalendarId == googleCalendarId }

    /** Types proposés pour un calendrier : génériques et propres à ce calendrier, actifs. */
    fun activeTypesFor(googleCalendarId: String): List<EventType> =
        eventTypes.filter { it.active && it.appliesTo(googleCalendarId) }

    /** Couleur affichée : celle du type générique, ou une nuance de la couleur de son calendrier. */
    fun colorOf(type: EventType): String {
        val calendar = calendarById(type.calendarId) ?: return type.color
        return TypeColors.shadeOf(calendar.color, type.shade)
    }

    /** Ordre d'affichage commun à la grille et à la feuille du jour (§9.1). */
    val sortedCalendars: List<AppCalendar>
        get() = calendars.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
}

// --- Éléments de l'API Google exposés par les repositories (§13.3) ---

/** Entrée de `calendarList` de l'utilisateur connecté. */
data class CalendarListItem(
    val googleCalendarId: String,
    val summary: String,
    val description: String,
    val role: CalendarRole?,
    val hidden: Boolean,
    val backgroundColor: String?,
    /** Adresse du propriétaire (agendas secondaires uniquement). */
    val ownerEmail: String? = null
)

/** Partage d'un agenda avec un compte Google. */
data class AclEntry(val email: String, val role: CalendarRole)

/** Famille trouvée par le marqueur de l'agenda de configuration (§8.1). */
data class FamilyCandidate(
    val configCalendarId: String,
    val familyName: String,
    val role: CalendarRole?,
    /** Créateur de la famille, affiché pour que le membre reconnaisse qui l'invite. */
    val ownerEmail: String? = null
)

// --- Multi-sélection (§9.3) : plan calculé AVANT exécution, affiché pour confirmation ---

data class BatchPlan(
    val googleCalendarId: String,
    val action: BatchAction,
    val toCreate: List<LocalDate>,
    val toReplace: List<AppEvent>,
    val toDelete: List<AppEvent>,
    val skipped: List<LocalDate>      // week-ends, fériés, ou jours conservés (SKIP)
) {
    val total: Int get() = toCreate.size + toReplace.size + toDelete.size
}

sealed class BatchAction {
    data class ApplyType(val typeId: String, val conflict: ConflictStrategy) : BatchAction()
    object Clear : BatchAction()
}

enum class ConflictStrategy { REPLACE, SKIP }

sealed class BatchProgress {
    data class Running(val processed: Int, val total: Int) : BatchProgress()
    data class Done(val succeeded: Int, val failed: List<BatchFailure>) : BatchProgress()
}

data class BatchFailure(val date: LocalDate, val reason: String)
