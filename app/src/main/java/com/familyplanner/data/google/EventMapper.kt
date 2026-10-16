package com.familyplanner.data.google

import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.model.AppEvent
import com.familyplanner.data.model.AppUser
import com.familyplanner.data.model.ConfigMeta
import com.familyplanner.data.model.EventType
import com.familyplanner.data.model.Holiday
import com.familyplanner.data.model.HolidaySource
import com.google.api.client.util.DateTime
import com.google.api.services.calendar.model.Event
import com.google.api.services.calendar.model.EventDateTime
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Conversion pure entre les événements Google et les modèles de l'application (§4).
 *
 * Aucune dépendance Android : tout est testé unitairement. Les dates all-day restent des
 * [LocalDate] de bout en bout, sans passer par un fuseau (§14.1).
 */
object EventMapper {

    const val CONFIG_MARKER = "familyplanner:config:v1"
    const val HOLIDAYS_MARKER = "familyplanner:holidays:v1"
    const val DEFAULT_PUBLIC_HOLIDAYS_CAL_ID = "fr.french#holiday@group.v.calendar.google.com"
    const val NOTE_MAX_LENGTH = 500

    const val CONFIG_CALENDAR_NAME = "config"
    const val HOLIDAYS_CALENDAR_NAME = "Congés collectifs"

    /** Titre dans Google Agenda d'un agenda créé par l'application. */
    fun calendarTitle(familyName: String, name: String) = "FamilyPlanner – $familyName – $name"

    /** Nom de famille lu dans le titre de l'agenda de config (aussi l'ancien « … (config) »). */
    fun familyNameFromConfigTitle(title: String): String =
        CONFIG_TITLE_REGEX.find(title)?.groupValues?.get(1) ?: title

    private val CONFIG_TITLE_REGEX = Regex("^FamilyPlanner – (.*?)(?: – $CONFIG_CALENDAR_NAME| \\($CONFIG_CALENDAR_NAME\\))$")

    /** Date des entrées techniques de l'agenda de configuration (§4.1). */
    val CONFIG_ENTRY_DATE: LocalDate = LocalDate.of(2000, 1, 1)

    // Clés de extendedProperties.private (44 caractères maximum)
    const val K_APP = "app"
    const val K_ENTRY = "entry"
    const val K_VERSION = "v"
    const val APP = "familyplanner"
    const val VERSION = "1"

    const val ENTRY_META = "META"
    const val ENTRY_USER = "USER_DEF"
    const val ENTRY_CALENDAR = "CALENDAR_DEF"
    const val ENTRY_TYPE = "EVENT_TYPE_DEF"
    const val ENTRY_DAY = "DAY"
    const val ENTRY_HOLIDAY = "HOLIDAY"

    const val META_EVENT_ID = "fpmeta"
    const val KIND_SCHOOL = "SCHOOL"

    private val ID_DATE = DateTimeFormatter.ofPattern("yyyyMMdd")

    // ---------------------------------------------------------------------------------------
    // Identifiants déterministes (caractères a-v et 0-9 uniquement)
    // ---------------------------------------------------------------------------------------

    /** `fp` + `yyyyMMdd` : Google refuse une seconde saisie pour la même date (HTTP 409). */
    fun dayEventId(date: LocalDate): String = "fp" + date.format(ID_DATE)

    fun userEventId(userId: String): String = "fpu" + userId.replace("-", "").lowercase()

    fun typeEventId(typeId: String): String = "fpt" + typeId.replace("-", "").lowercase()

    /** `fpc` + 32 premiers caractères hexadécimaux du SHA-256 du `googleCalendarId`. */
    fun calendarDefEventId(googleCalendarId: String): String = "fpc" + sha256Hex(googleCalendarId).take(32)

    private fun sha256Hex(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    // ---------------------------------------------------------------------------------------
    // Dates all-day
    // ---------------------------------------------------------------------------------------

    /** Début et fin exclusive d'un événement all-day couvrant [start]..[endInclusive]. */
    fun allDayRange(start: LocalDate, endInclusive: LocalDate = start): Pair<EventDateTime, EventDateTime> =
        dateOnly(start) to dateOnly(endInclusive.plusDays(1))

    private fun dateOnly(date: LocalDate) = EventDateTime().setDate(DateTime(date.toString()))

    /**
     * Date locale d'un [EventDateTime] : `date` pour un événement all-day ; pour un événement
     * transformé à la main en événement horaire, date locale de `dateTime` dans son propre décalage.
     */
    fun readDate(value: EventDateTime?): LocalDate? {
        value ?: return null
        value.date?.let { return LocalDate.parse(it.toStringRfc3339().take(10)) }
        val dateTime = value.dateTime ?: return null
        return Instant.ofEpochMilli(dateTime.value)
            .atOffset(ZoneOffset.ofTotalSeconds(dateTime.timeZoneShift * 60))
            .toLocalDate()
    }

    /** Dernier jour couvert : la fin Google est exclusive pour un all-day. */
    fun readEndInclusive(event: Event): LocalDate? {
        val start = readDate(event.start) ?: return null
        val end = event.end ?: return start
        return if (end.date != null) {
            maxOf(start, readDate(end)!!.minusDays(1))
        } else {
            maxOf(start, readDate(end) ?: start)
        }
    }

    // ---------------------------------------------------------------------------------------
    // Collections envoyées au client Google
    // ---------------------------------------------------------------------------------------

    // Le client Google copie les événements par réflexion (`clone()` avant chaque envoi) : il doit
    // pouvoir instancier chaque collection. Les collections immuables de Kotlin (`emptyList()`,
    // `mapOf` à un élément) le font échouer avant toute requête : on n'utilise que des
    // collections Java mutables.

    /** Aucun rappel : pas de notification parasite (§4.2). */
    private fun noReminders() = Event.Reminders().setUseDefault(false).setOverrides(ArrayList())

    private fun privateProperties(values: Map<String, String>) =
        Event.ExtendedProperties().setPrivate(LinkedHashMap(values))

    // ---------------------------------------------------------------------------------------
    // Saisies du jour (§4.2)
    // ---------------------------------------------------------------------------------------

    fun privateProps(event: Event): Map<String, String> = event.extendedProperties?.private.orEmpty()

    private fun isApp(props: Map<String, String>, entry: String) =
        props[K_APP] == APP && props[K_ENTRY] == entry

    /** Événement complet d'une saisie, utilisé pour `INSERT` comme pour `PATCH`. */
    fun dayEvent(date: LocalDate, typeId: String, label: String, note: String, userId: String): Event {
        val (start, end) = allDayRange(date)
        return Event()
            .setStart(start)
            .setEnd(end)
            .setSummary(label)
            .setDescription(note.take(NOTE_MAX_LENGTH))
            .setTransparency("transparent")
            .setReminders(noReminders())
            .setExtendedProperties(
                privateProperties(
                    mapOf(
                        K_APP to APP, K_ENTRY to ENTRY_DAY, K_VERSION to VERSION,
                        "typeId" to typeId, "updatedBy" to userId
                    )
                )
            )
    }

    /**
     * Lecture d'une saisie. Renvoie `null` pour un événement étranger à l'application ou annulé :
     * on peut ajouter des événements à la main sans perturber l'application.
     */
    fun toAppEvent(googleCalendarId: String, event: Event): AppEvent? {
        if (event.status == "cancelled") return null
        val props = privateProps(event)
        if (!isApp(props, ENTRY_DAY)) return null
        val date = readDate(event.start) ?: return null
        return AppEvent(
            googleEventId = event.id ?: return null,
            googleCalendarId = googleCalendarId,
            date = date,
            typeId = props["typeId"].orEmpty(),
            note = event.description.orEmpty(),
            updatedBy = props["updatedBy"],
            updatedAt = event.updated?.let { Instant.ofEpochMilli(it.value) } ?: Instant.EPOCH,
            etag = event.etag.orEmpty()
        )
    }

    /**
     * Une saisie par date : la plus récente (champ `updated`) est affichée, marquée « doublon »
     * s'il y en a d'autres. Les ID des autres sont conservés pour le nettoyage.
     */
    fun dedupeByDate(events: List<AppEvent>): Map<LocalDate, AppEvent> =
        events.groupBy { it.date }.mapValues { (_, sameDay) ->
            val sorted = sameDay.sortedByDescending { it.updatedAt }
            val latest = sorted.first()
            if (sorted.size == 1) latest
            else latest.copy(hasDuplicates = true, duplicateIds = sorted.drop(1).map { it.googleEventId })
        }

    // ---------------------------------------------------------------------------------------
    // Jours fériés et congés collectifs (§4.3)
    // ---------------------------------------------------------------------------------------

    /** Vacances scolaires : `fps` + 32 caractères du SHA-256 de la zone, des dates et du libellé. */
    fun schoolHolidayEventId(holiday: Holiday): String =
        "fps" + sha256Hex("${holiday.zone}|${holiday.start}|${holiday.endInclusive}|${holiday.label}").take(32)

    fun collectiveHolidayEvent(holiday: Holiday): Event {
        val (start, end) = allDayRange(holiday.start, holiday.endInclusive)
        val props = mutableMapOf(K_APP to APP, K_ENTRY to ENTRY_HOLIDAY, K_VERSION to VERSION)
        if (holiday.source == HolidaySource.SCHOOL) {
            props["kind"] = KIND_SCHOOL
            holiday.zone?.let { props["zone"] = it }
        }
        return Event()
            .setStart(start)
            .setEnd(end)
            .setSummary(holiday.label)
            .setTransparency("transparent")
            .setReminders(noReminders())
            .setExtendedProperties(privateProperties(props))
    }

    fun toCollectiveHoliday(event: Event): Holiday? {
        if (event.status == "cancelled") return null
        val props = privateProps(event)
        if (!isApp(props, ENTRY_HOLIDAY)) return null
        val start = readDate(event.start) ?: return null
        val school = props["kind"] == KIND_SCHOOL
        return Holiday(
            label = event.summary.orEmpty().ifBlank { if (school) "Vacances scolaires" else "Congé collectif" },
            start = start,
            endInclusive = readEndInclusive(event) ?: start,
            source = if (school) HolidaySource.SCHOOL else HolidaySource.COLLECTIVE,
            googleEventId = event.id,
            zone = props["zone"]
        )
    }

    /**
     * Jour férié de l'agenda public Google. Les « observances » (fêtes non chômées) sont écartées :
     * Google les signale dans la description (« Observance », « Fête » selon la langue) — à
     * confirmer par le prototype P3 (§15).
     */
    fun toPublicHoliday(event: Event): Holiday? {
        if (event.status == "cancelled") return null
        if (isObservance(event.description)) return null
        val start = readDate(event.start) ?: return null
        return Holiday(
            label = event.summary.orEmpty(),
            start = start,
            endInclusive = readEndInclusive(event) ?: start,
            source = HolidaySource.PUBLIC,
            googleEventId = event.id
        )
    }

    fun isObservance(description: String?): Boolean {
        val text = description?.lowercase() ?: return false
        return "observance" in text
    }

    // ---------------------------------------------------------------------------------------
    // Entrées de configuration (§4.1) : une clé par champ
    // ---------------------------------------------------------------------------------------

    private fun configEvent(title: String, entry: String, fields: Map<String, String>): Event {
        val (start, end) = allDayRange(CONFIG_ENTRY_DATE)
        return Event()
            .setStart(start)
            .setEnd(end)
            .setSummary(title)
            .setTransparency("transparent")
            .setReminders(noReminders())
            .setExtendedProperties(
                privateProperties(
                    mapOf(K_APP to APP, K_ENTRY to entry, K_VERSION to VERSION) + fields
                )
            )
    }

    fun metaEvent(meta: ConfigMeta): Event = configEvent(
        "[Config] Famille – ${meta.familyName}", ENTRY_META,
        buildMap {
            put("familyName", meta.familyName)
            put("holidaysCalId", meta.holidaysCalId)
            meta.publicHolidaysCalId?.let { put("publicHolidaysCalId", it) }
            put("setupCompleted", meta.setupCompleted.toString())
            meta.schoolZone?.let { put("schoolZone", it) }
        }
    )

    fun userEvent(user: AppUser): Event = configEvent(
        "[Config] Membre – ${user.displayName}", ENTRY_USER,
        mapOf("userId" to user.userId, "displayName" to user.displayName, "email" to user.googleEmail.lowercase())
    )

    fun calendarDefEvent(calendar: AppCalendar): Event = configEvent(
        "[Config] Calendrier – ${calendar.name}", ENTRY_CALENDAR,
        mapOf("googleCalendarId" to calendar.googleCalendarId, "name" to calendar.name, "color" to calendar.color)
    )

    fun eventTypeEvent(type: EventType): Event = configEvent(
        "[Config] Type – ${type.label}", ENTRY_TYPE,
        buildMap {
            put("typeId", type.typeId)
            put("label", type.label)
            put("color", type.color)
            put("active", type.active.toString())
            put("code", type.code)
            type.calendarId?.let { put("calendarId", it) }
            type.shade?.let { put("shade", it.toString()) }
        }
    )

    /** Contenu de l'agenda de configuration, avant assemblage en `AppConfig`. */
    data class ParsedConfig(
        val meta: ConfigMeta?,
        val users: List<AppUser>,
        val calendars: List<AppCalendar>,
        val eventTypes: List<EventType>
    )

    /** Une entrée mal formée est ignorée sans faire échouer le chargement. */
    fun parseConfig(events: List<Event>): ParsedConfig {
        var meta: ConfigMeta? = null
        val users = mutableListOf<AppUser>()
        val calendars = mutableListOf<AppCalendar>()
        val types = mutableListOf<EventType>()
        for (event in events) {
            if (event.status == "cancelled") continue
            val p = privateProps(event)
            if (p[K_APP] != APP) continue
            when (p[K_ENTRY]) {
                ENTRY_META -> {
                    val name = p["familyName"] ?: continue
                    val holidaysCalId = p["holidaysCalId"] ?: continue
                    meta = ConfigMeta(
                        familyName = name,
                        holidaysCalId = holidaysCalId,
                        publicHolidaysCalId = p["publicHolidaysCalId"]?.ifBlank { null },
                        setupCompleted = p["setupCompleted"] == "true",
                        schemaVersion = p[K_VERSION]?.toIntOrNull() ?: 1,
                        schoolZone = p["schoolZone"]?.ifBlank { null }
                    )
                }
                ENTRY_USER -> {
                    users += AppUser(
                        userId = p["userId"] ?: continue,
                        displayName = p["displayName"] ?: continue,
                        googleEmail = p["email"]?.lowercase() ?: continue
                    )
                }
                ENTRY_CALENDAR -> {
                    calendars += AppCalendar(
                        googleCalendarId = p["googleCalendarId"] ?: continue,
                        name = p["name"] ?: continue,
                        color = p["color"]?.takeIf { isValidColor(it) } ?: DEFAULT_COLOR
                    )
                }
                ENTRY_TYPE -> {
                    types += EventType(
                        typeId = p["typeId"] ?: continue,
                        label = p["label"] ?: continue,
                        color = p["color"]?.takeIf { isValidColor(it) } ?: DEFAULT_COLOR,
                        active = p["active"] != "false",
                        code = p["code"].orEmpty(),
                        calendarId = p["calendarId"]?.ifBlank { null },
                        shade = p["shade"]?.toIntOrNull()
                    )
                }
            }
        }
        return ParsedConfig(
            meta,
            users.distinctBy { it.userId },
            calendars.distinctBy { it.googleCalendarId },
            types.distinctBy { it.typeId }
        )
    }

    const val DEFAULT_COLOR = "#9E9E9E"

    private val COLOR_REGEX = Regex("^#[0-9a-fA-F]{6}$")

    /** Une couleur mal formée ne doit jamais faire planter l'affichage (B18). */
    fun isValidColor(color: String): Boolean = COLOR_REGEX.matches(color)
}
