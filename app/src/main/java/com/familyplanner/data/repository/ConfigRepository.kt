package com.familyplanner.data.repository

import com.familyplanner.data.model.AclRule
import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.model.AppConfig
import com.familyplanner.data.model.AppUser
import com.familyplanner.data.model.EventType

/**
 * ConfigRepository — Interface de la couche de persistance de la configuration FamilyPlanner.
 *
 * Toutes les données de configuration sont stockées sous forme d'événements all-day
 * dans l'agenda Google "FamilyPlanner_Config".
 *
 * Chaque type d'entrée est identifié par la clé "fpType" dans extendedProperties.private :
 *   - USER_DEF       → AppUser
 *   - CALENDAR_DEF   → AppCalendar
 *   - EVENT_TYPE_DEF → EventType
 *   - ACL_RULE       → AclRule
 */
interface ConfigRepository {

    /**
     * Charge la configuration complète depuis FamilyPlanner_Config.
     *
     * @return [AppConfig] avec users, calendriers, types et ACL.
     * @throws Exception si l'agenda n'existe pas ou si l'API est injoignable.
     */
    suspend fun loadConfig(): AppConfig

    /**
     * Vérifie si c'est le premier lancement (absence de FamilyPlanner_Config).
     *
     * @return true si FamilyPlanner_Config n'existe pas encore.
     */
    suspend fun isFirstLaunch(): Boolean

    /**
     * Crée ou met à jour l'entrée USER_DEF pour cet utilisateur.
     *
     * Si un USER_DEF avec le même [AppUser.userId] existe déjà, il est supprimé puis recréé.
     */
    suspend fun saveUser(user: AppUser)

    /**
     * Supprime l'entrée USER_DEF correspondant à [userId].
     */
    suspend fun deleteUser(userId: String)

    /**
     * Crée ou met à jour l'entrée CALENDAR_DEF pour ce calendrier applicatif.
     */
    suspend fun saveCalendarDef(calendar: AppCalendar)

    /**
     * Supprime l'entrée CALENDAR_DEF correspondant à [calendarId].
     */
    suspend fun deleteCalendarDef(calendarId: String)

    /**
     * Crée ou met à jour l'entrée EVENT_TYPE_DEF pour ce type de journée.
     */
    suspend fun saveEventType(eventType: EventType)

    /**
     * Supprime l'entrée EVENT_TYPE_DEF correspondant à [typeId].
     */
    suspend fun deleteEventType(typeId: String)

    /**
     * Crée ou met à jour une règle ACL.
     *
     * Chaque combinaison (calendarId, userId) est unique.
     */
    suspend fun saveAclRule(rule: AclRule)

    /**
     * Supprime la règle ACL pour la combinaison (calendarId, userId).
     */
    suspend fun deleteAclRule(calendarId: String, userId: String)

    /**
     * Injecte manuellement l'ID Google de l'agenda FamilyPlanner_Config.
     *
     * Appelé par [SetupWizardViewModel] immédiatement après la création de l'agenda,
     * avant toute autre opération de sauvegarde.
     */
    fun setConfigCalendarId(googleCalendarId: String)
}
