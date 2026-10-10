package com.familyplanner.data.repository

import com.familyplanner.data.google.ApiError
import com.familyplanner.data.google.ApiResult
import com.familyplanner.data.google.ErrorKind
import com.familyplanner.data.model.AclEntry
import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.model.AppConfig
import com.familyplanner.data.model.AppUser
import com.familyplanner.data.model.CalendarRole
import com.familyplanner.data.model.HolidaySource
import com.familyplanner.data.google.EventMapper
import com.familyplanner.data.holidays.SchoolHolidaysSource
import java.time.LocalDate
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import javax.inject.Inject
import javax.inject.Singleton

/** Partages d'un membre, tels que lus dans les ACL Google. */
data class MemberAccess(
    val user: AppUser,
    val isAdmin: Boolean,
    val roles: Map<String, CalendarRole>,   // googleCalendarId → rôle
    /**
     * Calendriers créés par ce membre. Google en fait leur propriétaire définitif : ce droit ne
     * peut être ni abaissé ni retiré par un autre compte.
     */
    val ownedCalendars: Set<String> = emptySet(),
    /** Créateur de l'agenda de configuration : il reste administrateur. */
    val isFamilyOwner: Boolean = false
)

/** Résultat d'une invitation ou d'une modification de membre. */
data class MemberSaveResult(
    /** Partages en échec (libellés), à réessayer. */
    val failures: List<String>,
    /** Calendriers créés par le membre : son droit de propriétaire y est conservé. */
    val keptAsOwner: List<String>
)

/**
 * Opérations d'administration composées de plusieurs appels (§6.3, §9.5). Partagées par
 * l'assistant et les écrans d'administration, pour n'avoir qu'une implémentation.
 *
 * Les droits sont les partages Google : rien n'est stocké dans la config à ce sujet.
 */
@Singleton
class FamilyAdminService @Inject constructor(
    private val calendars: GoogleCalendarRepository,
    private val configRepository: ConfigRepository,
    private val schoolHolidays: SchoolHolidaysSource
) {

    /**
     * Zone de vacances scolaires (« A », « B », « C » ou `null`) : enregistrée dans `META`, puis
     * les vacances de la zone sont importées dans l'agenda des congés collectifs. Les périodes
     * d'une autre zone sont supprimées. Relançable sans doublon (ID déterministes).
     * Renvoie le nombre de périodes de la zone.
     */
    suspend fun applySchoolZone(config: AppConfig, zone: String?, today: LocalDate = LocalDate.now()): ApiResult<Int> {
        val saved = configRepository.saveMeta(config.configCalendarId, config.meta.copy(schoolZone = zone))
        if (saved !is ApiResult.Ok) return saved as ApiResult.Err

        val from = today.minusYears(1)
        val existing = calendars.getHolidays(config.meta.holidaysCalId, null, from.minusYears(1), today.plusYears(10))
        if (existing !is ApiResult.Ok) return existing as ApiResult.Err
        val imported = existing.value.filter { it.source == HolidaySource.SCHOOL }

        val wanted = if (zone == null) emptyList() else when (val fetched = schoolHolidays.fetch(zone, from)) {
            is ApiResult.Ok -> fetched.value
            is ApiResult.Err -> return fetched
        }
        val wantedIds = wanted.map { EventMapper.schoolHolidayEventId(it) }.toSet()
        val importedIds = imported.mapNotNull { it.googleEventId }.toSet()

        val failures = coroutineScope {
            val deletions = imported.filter { it.googleEventId !in wantedIds && it.googleEventId != null }
                .map { async { calendars.deleteCollectiveHoliday(config.meta.holidaysCalId, it.googleEventId!!) } }
            val insertions = wanted.filter { EventMapper.schoolHolidayEventId(it) !in importedIds }
                .map { async { calendars.saveCollectiveHoliday(config.meta.holidaysCalId, it) } }
            (deletions + insertions).awaitAll().filterIsInstance<ApiResult.Err>()
        }
        return failures.firstOrNull() ?: ApiResult.Ok(wanted.size)
    }

    /**
     * Crée l'agenda Google d'un calendrier et son `CALENDAR_DEF`. Un agenda créé lors d'une
     * tentative interrompue (même nom, marqué pour cette famille, sans `CALENDAR_DEF`) est réutilisé.
     */
    suspend fun createCalendar(config: AppConfig, name: String, color: String, otherAdminEmails: List<String>): ApiResult<AppCalendar> {
        val marker = "$CALENDAR_MARKER config=${config.configCalendarId}"
        val known = config.calendars.map { it.googleCalendarId }.toSet()
        val title = EventMapper.calendarTitle(config.meta.familyName, name)
        val list = calendars.listMyCalendars()
        if (list !is ApiResult.Ok) return list as ApiResult.Err
        val orphan = list.value.firstOrNull {
            marker in it.description && it.googleCalendarId !in known && it.summary == title && it.role == CalendarRole.OWNER
        }
        val id = orphan?.googleCalendarId ?: run {
            val created = calendars.createCalendar(title, "Calendrier de la famille ${config.meta.familyName}, géré par FamilyPlanner.\n$marker")
            if (created !is ApiResult.Ok) return created as ApiResult.Err
            created.value
        }
        val calendar = AppCalendar(id, name, color)
        val saved = configRepository.saveCalendarDef(config.configCalendarId, calendar)
        if (saved !is ApiResult.Ok) return saved as ApiResult.Err
        calendars.subscribe(id, color, hidden = false)
        otherAdminEmails.forEach { calendars.setAcl(id, it, CalendarRole.OWNER) }
        return ApiResult.Ok(calendar)
    }

    /** Admins = rôle `owner` sur l'agenda de configuration (§6.1). */
    suspend fun adminEmails(config: AppConfig): ApiResult<Set<String>> =
        when (val acl = calendars.listAcl(config.configCalendarId)) {
            is ApiResult.Ok -> ApiResult.Ok(acl.value.filter { it.role == CalendarRole.OWNER }.map { it.email }.toSet())
            is ApiResult.Err -> acl
        }

    /** Membres avec leurs droits, lus dans les ACL de la config et de chaque calendrier. */
    suspend fun loadMemberAccess(config: AppConfig): ApiResult<List<MemberAccess>> = coroutineScope {
        val configAcl = async { calendars.listAcl(config.configCalendarId) }
        val calendarAcls = config.calendars.map { cal -> cal.googleCalendarId to async { calendars.listAcl(cal.googleCalendarId) } }
        val owners = async { dataOwners() }
        val admins = when (val result = configAcl.await()) {
            is ApiResult.Ok -> result.value.filter { it.role == CalendarRole.OWNER }.map { it.email }.toSet()
            is ApiResult.Err -> return@coroutineScope result
        }
        // Un calendrier introuvable (supprimé ailleurs) n'empêche pas d'afficher les autres.
        val aclByCalendar: Map<String, List<AclEntry>> = calendarAcls.associate { (id, deferred) ->
            id to (deferred.await().getOrNull() ?: emptyList())
        }
        val ownerByCalendar = owners.await()
        ApiResult.Ok(config.users.map { user ->
            MemberAccess(
                user = user,
                isAdmin = user.googleEmail in admins,
                roles = aclByCalendar.mapNotNull { (calId, acl) ->
                    acl.firstOrNull { it.email == user.googleEmail }?.let { calId to it.role }
                }.toMap(),
                ownedCalendars = config.calendars.map { it.googleCalendarId }
                    .filter { ownerByCalendar[it] == user.googleEmail }.toSet(),
                isFamilyOwner = ownerByCalendar[config.configCalendarId] == user.googleEmail
            )
        })
    }

    /**
     * Invitation ou modification d'un membre (§6.3) : `USER_DEF`, puis partages Google.
     * - admin : `owner` sur la config, les congés collectifs et tous les calendriers ;
     * - sinon : `reader` sur la config et les congés, et le rôle choisi (ou aucun) par calendrier.
     * Renvoie les partages qui ont échoué (l'admin peut réessayer).
     */
    suspend fun saveMember(
        config: AppConfig, user: AppUser, isAdmin: Boolean, roles: Map<String, CalendarRole?>
    ): ApiResult<MemberSaveResult> {
        val normalized = user.copy(googleEmail = user.googleEmail.trim().lowercase(), displayName = user.displayName.trim())
        val saved = configRepository.saveUser(config.configCalendarId, normalized)
        if (saved !is ApiResult.Ok) return saved as ApiResult.Err
        val email = normalized.googleEmail

        // Le créateur d'un agenda en reste propriétaire : on ne touche pas à son droit (Google
        // refuserait, et chaque nouvel essai échouerait de la même façon).
        val owners = dataOwners()
        val ownedByMember = owners.filterValues { it == email }.keys
        val kept = config.calendars.filter { it.googleCalendarId in ownedByMember }.map { it.name }

        val operations: List<Pair<String, suspend () -> ApiResult<Unit>>> = buildList {
            val techRole = if (isAdmin) CalendarRole.OWNER else CalendarRole.READER
            if (config.configCalendarId !in ownedByMember) {
                add("configuration" to { calendars.setAcl(config.configCalendarId, email, techRole) })
            }
            if (config.meta.holidaysCalId !in ownedByMember) {
                add("congés collectifs" to { calendars.setAcl(config.meta.holidaysCalId, email, techRole) })
            }
            config.calendars.filter { it.googleCalendarId !in ownedByMember }.forEach { cal ->
                val role = if (isAdmin) CalendarRole.OWNER else roles[cal.googleCalendarId]
                add(cal.name to {
                    if (role == null) calendars.removeAcl(cal.googleCalendarId, email)
                    else calendars.setAcl(cal.googleCalendarId, email, role)
                })
            }
        }
        val failures = coroutineScope {
            operations.map { (label, op) -> async { label.takeIf { op() !is ApiResult.Ok } } }.awaitAll().filterNotNull()
        }
        return ApiResult.Ok(MemberSaveResult(failures, kept))
    }

    /**
     * Propriétaire des données de chaque agenda visible (`dataOwner`, en minuscules). Un échec
     * de lecture donne une carte vide : on tente alors toutes les modifications, comme avant.
     */
    private suspend fun dataOwners(): Map<String, String> =
        calendars.listMyCalendars().getOrNull().orEmpty()
            .mapNotNull { item -> item.ownerEmail?.let { item.googleCalendarId to it } }.toMap()

    /**
     * Retrait d'un membre : tous ses partages, puis son `USER_DEF`. Ses saisies restent. Les
     * calendriers qu'il a créés restent à lui : Google ne permet pas de lui en retirer l'accès.
     */
    suspend fun removeMember(config: AppConfig, user: AppUser): ApiResult<Unit> {
        val ownedByMember = dataOwners().filterValues { it == user.googleEmail }.keys
        val ids = (listOf(config.configCalendarId, config.meta.holidaysCalId) + config.calendars.map { it.googleCalendarId })
            .filter { it !in ownedByMember }
        val failed = coroutineScope {
            ids.map { id -> async { calendars.removeAcl(id, user.googleEmail) } }.awaitAll().firstOrNull { it !is ApiResult.Ok }
        }
        if (failed != null) return failed
        return configRepository.deleteUser(config.configCalendarId, user.userId)
    }

    /** Suppression définitive d'un calendrier et de ses saisies, puis de son `CALENDAR_DEF`. */
    suspend fun deleteCalendar(config: AppConfig, googleCalendarId: String): ApiResult<Unit> {
        val deleted = calendars.deleteCalendar(googleCalendarId)
        if (deleted !is ApiResult.Ok && deleted.errorOrNull()?.kind != ErrorKind.NOT_FOUND) return deleted
        // Ses types propres n'ont plus d'usage : leurs saisies ont disparu avec l'agenda.
        config.eventTypes.filter { it.calendarId == googleCalendarId }.forEach {
            configRepository.deleteEventType(config.configCalendarId, it.typeId)
        }
        return configRepository.deleteCalendarDef(config.configCalendarId, googleCalendarId)
    }

    companion object {
        const val CALENDAR_MARKER = "familyplanner:calendar:v1"

        fun validateEmail(email: String): ApiError? =
            if (Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$").matches(email.trim())) null
            else ApiError(ErrorKind.UNKNOWN, detail = "adresse invalide")
    }
}
