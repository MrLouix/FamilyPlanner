package com.familyplanner.data.session

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore by preferencesDataStore(name = "familyplanner")

/** Préférences locales à l'appareil (§13.1) : famille mémorisée et filtre des calendriers. */
@Singleton
class PreferencesStore @Inject constructor(@ApplicationContext private val context: Context) {

    private val configCalendarIdKey = stringPreferencesKey("configCalendarId")
    private val hiddenCalendarsKey = stringSetPreferencesKey("hiddenCalendars")

    suspend fun configCalendarId(): String? = context.dataStore.data.first()[configCalendarIdKey]

    suspend fun setConfigCalendarId(id: String?) {
        context.dataStore.edit { if (id == null) it.remove(configCalendarIdKey) else it[configCalendarIdKey] = id }
    }

    /** Calendriers masqués par le filtre. Par défaut, tous sont affichés. */
    val hiddenCalendars: Flow<Set<String>> = context.dataStore.data.map { it[hiddenCalendarsKey].orEmpty() }

    suspend fun setHiddenCalendars(ids: Set<String>) {
        context.dataStore.edit { it[hiddenCalendarsKey] = ids }
    }

    /** Changement de famille : famille mémorisée et filtre (propre à ses calendriers) effacés. */
    suspend fun clearFamily() {
        context.dataStore.edit {
            it.remove(configCalendarIdKey)
            it.remove(hiddenCalendarsKey)
        }
    }

    suspend fun clear() {
        context.dataStore.edit { it.clear() }
    }
}
