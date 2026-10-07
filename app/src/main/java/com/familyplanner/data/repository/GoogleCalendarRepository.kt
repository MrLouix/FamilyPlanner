package com.familyplanner.data.repository

import com.familyplanner.data.google.ApiResult
import com.familyplanner.data.model.AclEntry
import com.familyplanner.data.model.AppEvent
import com.familyplanner.data.model.CalendarListItem
import com.familyplanner.data.model.CalendarRole
import com.familyplanner.data.model.Holiday
import java.time.LocalDate

/** Accès aux agendas, saisies, jours fériés et partages (§13.3). */
interface GoogleCalendarRepository {
    // Agendas
    suspend fun createCalendar(name: String, description: String = ""): ApiResult<String>
    suspend fun renameCalendar(googleCalendarId: String, newName: String): ApiResult<Unit>
    suspend fun deleteCalendar(googleCalendarId: String): ApiResult<Unit>
    suspend fun listMyCalendars(): ApiResult<List<CalendarListItem>>
    /** Ajoute l'agenda à la liste de l'utilisateur (ou met à jour couleur et visibilité). */
    suspend fun subscribe(googleCalendarId: String, color: String?, hidden: Boolean): ApiResult<CalendarListItem>

    // Saisies du jour
    suspend fun getEvents(googleCalendarId: String, from: LocalDate, toExclusive: LocalDate): ApiResult<List<AppEvent>>
    suspend fun getDay(googleCalendarId: String, date: LocalDate): ApiResult<AppEvent?>
    suspend fun saveDay(
        googleCalendarId: String, date: LocalDate, typeId: String, label: String,
        note: String, userId: String, existing: AppEvent?
    ): ApiResult<SaveOutcome>
    suspend fun deleteDay(event: AppEvent): ApiResult<Unit>
    suspend fun countEventsByType(googleCalendarIds: List<String>, typeId: String): ApiResult<Int>
    /** Saisies d'un type à partir d'une date (renommage d'un type, §9.5). */
    suspend fun findEventsByType(googleCalendarId: String, typeId: String, from: LocalDate): ApiResult<List<AppEvent>>
    suspend fun retitleDay(event: AppEvent, newLabel: String): ApiResult<Unit>

    // Jours fériés et congés collectifs
    suspend fun getHolidays(
        collectiveCalId: String, publicCalId: String?, from: LocalDate, toExclusive: LocalDate
    ): ApiResult<List<Holiday>>
    suspend fun saveCollectiveHoliday(collectiveCalId: String, holiday: Holiday): ApiResult<Unit>
    suspend fun deleteCollectiveHoliday(collectiveCalId: String, googleEventId: String): ApiResult<Unit>

    // Partages
    suspend fun listAcl(googleCalendarId: String): ApiResult<List<AclEntry>>
    suspend fun setAcl(googleCalendarId: String, email: String, role: CalendarRole): ApiResult<Unit>
    suspend fun removeAcl(googleCalendarId: String, email: String): ApiResult<Unit>
}

sealed class SaveOutcome {
    data class Saved(val event: AppEvent) : SaveOutcome()
    /** 412, ou 409 cas b : un autre membre a enregistré ce jour entre-temps. */
    data class Conflict(val current: AppEvent) : SaveOutcome()
}
