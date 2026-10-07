package com.familyplanner.data.repository

import com.familyplanner.data.google.ApiResult
import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.model.AppConfig
import com.familyplanner.data.model.AppUser
import com.familyplanner.data.model.ConfigMeta
import com.familyplanner.data.model.EventType
import com.familyplanner.data.model.FamilyCandidate

/**
 * Agenda de configuration (§4.1). Chaque entrée a un ID d'événement déterministe : enregistrer
 * deux fois la même entrée ne crée jamais de doublon.
 */
interface ConfigRepository {
    /** Recherche par marqueur dans la liste d'agendas de l'utilisateur (§8.1). */
    suspend fun discoverFamilies(): ApiResult<List<FamilyCandidate>>
    /** Ajoute l'agenda de config à la liste de l'utilisateur à partir du code d'invitation (§8.2). */
    suspend fun joinWithCode(code: String): ApiResult<FamilyCandidate>
    /**
     * Étape 2 de l'assistant, idempotente : agenda de config (avec marqueur), agenda des congés
     * collectifs, `META` et `USER_DEF` de l'admin. Chaque élément déjà présent est réutilisé.
     * [existingConfigCalendarId] est l'ID mémorisé lors d'une tentative précédente.
     */
    suspend fun createInfrastructure(
        familyName: String, admin: AppUser, existingConfigCalendarId: String?,
        onConfigCalendarCreated: suspend (String) -> Unit
    ): ApiResult<String>
    suspend fun loadConfig(configCalendarId: String): ApiResult<AppConfig>
    suspend fun saveMeta(configCalendarId: String, meta: ConfigMeta): ApiResult<Unit>
    suspend fun saveUser(configCalendarId: String, user: AppUser): ApiResult<Unit>
    suspend fun deleteUser(configCalendarId: String, userId: String): ApiResult<Unit>
    suspend fun saveCalendarDef(configCalendarId: String, calendar: AppCalendar): ApiResult<Unit>
    suspend fun deleteCalendarDef(configCalendarId: String, googleCalendarId: String): ApiResult<Unit>
    suspend fun saveEventType(configCalendarId: String, eventType: EventType): ApiResult<Unit>
    /** L'appelant vérifie d'abord que le type n'est utilisé nulle part. */
    suspend fun deleteEventType(configCalendarId: String, typeId: String): ApiResult<Unit>

    companion object {
        /** Détail de l'erreur de [loadConfig] quand l'agenda existe mais sans entrée `META`. */
        const val META_MISSING = "META absente"
    }
}
