package com.familyplanner.data.repository

import com.familyplanner.data.google.ApiResult
import com.familyplanner.data.holidays.SchoolHolidaysSource
import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.model.AppConfig
import com.familyplanner.data.model.AppUser
import com.familyplanner.data.model.CalendarRole
import com.familyplanner.data.model.ConfigMeta
import com.familyplanner.data.model.EventType
import com.familyplanner.data.model.FamilyCandidate
import com.familyplanner.testing.FakeCalendarRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FamilyAdminServiceTest {

    private val a = "a@gmail.com"
    private val b = "b@gmail.com"
    private val userB = AppUser("u-b", "B", b)
    private val config = AppConfig(
        "config", ConfigMeta("Famille", "holidays", null, true), listOf(AppUser("u-a", "A", a), userB),
        listOf(AppCalendar("cal-a", "Calendrier A", "#4285F4"), AppCalendar("cal-b", "Créé par B", "#34A853")),
        emptyList()
    )

    /** Seul l'enregistrement des membres est utilisé ici. */
    private class FakeConfigRepository : ConfigRepository {
        val users = mutableListOf<AppUser>()
        override suspend fun saveUser(configCalendarId: String, user: AppUser): ApiResult<Unit> { users += user; return ApiResult.Ok(Unit) }
        override suspend fun deleteUser(configCalendarId: String, userId: String): ApiResult<Unit> { users.removeAll { it.userId == userId }; return ApiResult.Ok(Unit) }
        override suspend fun discoverFamilies(): ApiResult<List<FamilyCandidate>> = TODO()
        override suspend fun joinWithCode(code: String): ApiResult<FamilyCandidate> = TODO()
        override suspend fun createInfrastructure(familyName: String, admin: AppUser, existingConfigCalendarId: String?, onConfigCalendarCreated: suspend (String) -> Unit): ApiResult<String> = TODO()
        override suspend fun loadConfig(configCalendarId: String): ApiResult<AppConfig> = TODO()
        override suspend fun saveMeta(configCalendarId: String, meta: ConfigMeta): ApiResult<Unit> = TODO()
        override suspend fun saveCalendarDef(configCalendarId: String, calendar: AppCalendar): ApiResult<Unit> = TODO()
        override suspend fun deleteCalendarDef(configCalendarId: String, googleCalendarId: String): ApiResult<Unit> = TODO()
        override suspend fun saveEventType(configCalendarId: String, eventType: EventType): ApiResult<Unit> = TODO()
        override suspend fun deleteEventType(configCalendarId: String, typeId: String): ApiResult<Unit> = TODO()
    }

    /** A a créé la famille ; B, admin, a créé « Créé par B ». */
    private fun google() = FakeCalendarRepository().apply {
        calendarOwners["config"] = a
        calendarOwners["holidays"] = a
        calendarOwners["cal-a"] = a
        calendarOwners["cal-b"] = b
        listOf("config", "holidays", "cal-a").forEach { acl[it] = mutableMapOf(b to CalendarRole.OWNER) }
        acl["cal-b"] = mutableMapOf(a to CalendarRole.OWNER)
    }

    @Test
    fun `rétrograder un admin qui a créé un calendrier aboutit, sans toucher à ce calendrier`() = runTest {
        val google = google()
        val service = FamilyAdminService(google, FakeConfigRepository(), SchoolHolidaysSource())

        val result = service.saveMember(config, userB, isAdmin = false, roles = mapOf("cal-a" to CalendarRole.READER, "cal-b" to CalendarRole.READER))

        val saved = (result as ApiResult.Ok).value
        assertTrue("aucun échec : ${saved.failures}", saved.failures.isEmpty())
        assertEquals(listOf("Créé par B"), saved.keptAsOwner)
        assertEquals(CalendarRole.READER, google.acl["config"]!![b])
        assertEquals(CalendarRole.READER, google.acl["holidays"]!![b])
        assertEquals(CalendarRole.READER, google.acl["cal-a"]!![b])
    }

    @Test
    fun `les droits lus signalent les calendriers créés et le créateur de la famille`() = runTest {
        val service = FamilyAdminService(google(), FakeConfigRepository(), SchoolHolidaysSource())
        val members = (service.loadMemberAccess(config) as ApiResult.Ok).value.associateBy { it.user.googleEmail }

        assertEquals(setOf("cal-b"), members.getValue(b).ownedCalendars)
        assertTrue(members.getValue(a).isFamilyOwner)
        assertEquals(false, members.getValue(b).isFamilyOwner)
    }

    @Test
    fun `retirer un membre qui a créé un calendrier aboutit`() = runTest {
        val google = google()
        val configRepository = FakeConfigRepository().apply { users += userB }
        val result = FamilyAdminService(google, configRepository, SchoolHolidaysSource()).removeMember(config, userB)

        assertTrue(result.isOk)
        assertTrue(configRepository.users.isEmpty())
        assertEquals(null, google.acl["cal-a"]!![b])
    }
}
