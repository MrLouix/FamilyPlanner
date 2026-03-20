package com.familyplanner.data.model

import java.time.LocalDate

data class AppUser(
    val userId: String,
    val displayName: String,
    val googleEmail: String,
    val isAdmin: Boolean
)

data class AppCalendar(
    val calendarId: String,
    val name: String,
    val color: String,
    val googleCalendarId: String,
    val ownerId: String
)

data class EventType(
    val typeId: String,
    val label: String,
    val color: String,
    val category: EventCategory,
    val ownerId: String,
    val active: Boolean
)

enum class EventCategory { WORK, LEAVE, HOLIDAY, CUSTOM }

data class AppEvent(
    val googleEventId: String,
    val calendarId: String,
    val typeId: String,
    val date: LocalDate,
    val createdBy: String,
    val note: String = ""
)

data class AclRule(
    val calendarId: String,
    val userId: String,
    val role: AclRole
)

enum class AclRole { READER, WRITER, ADMIN }

data class AppConfig(
    val users: List<AppUser>,
    val calendars: List<AppCalendar>,
    val eventTypes: List<EventType>,
    val aclRules: List<AclRule>
)
