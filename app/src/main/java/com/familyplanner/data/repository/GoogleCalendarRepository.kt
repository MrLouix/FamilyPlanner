package com.familyplanner.data.repository

import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.model.AppEvent
import java.time.LocalDate

interface GoogleCalendarRepository {
    suspend fun listCalendars(): List<AppCalendar>
    suspend fun createCalendar(name: String, color: String): AppCalendar
    suspend fun renameCalendar(calendarId: String, newName: String)
    suspend fun deleteCalendar(calendarId: String)
    suspend fun getEvents(googleCalendarId: String, startDate: LocalDate, endDate: LocalDate): List<AppEvent>
    suspend fun createEvent(googleCalendarId: String, date: LocalDate, typeId: String, calendarId: String, userId: String, note: String = ""): AppEvent
    suspend fun updateEvent(googleEventId: String, googleCalendarId: String, newTypeId: String? = null, newNote: String? = null)
    suspend fun deleteEvent(googleEventId: String, googleCalendarId: String)
    suspend fun findEventsByTypeId(googleCalendarIds: List<String>, typeId: String): List<AppEvent>
    suspend fun setAcl(googleCalendarId: String, googleEmail: String, role: String)
    suspend fun removeAcl(googleCalendarId: String, googleEmail: String)
}
