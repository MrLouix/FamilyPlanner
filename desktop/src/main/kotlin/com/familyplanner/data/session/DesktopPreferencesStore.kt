package com.familyplanner.data.session

import com.familyplanner.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Préférences locales au poste (§13.1), même interface que la version Android (DataStore) :
 * famille mémorisée et filtre des calendriers, dans un fichier JSON.
 */
class PreferencesStore(private val file: File) {

    @Serializable
    private data class Stored(val configCalendarId: String? = null, val hiddenCalendars: Set<String> = emptySet())

    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()
    private var loaded = false
    private val state = MutableStateFlow(Stored())

    suspend fun configCalendarId(): String? = current().configCalendarId

    suspend fun setConfigCalendarId(id: String?) = edit { it.copy(configCalendarId = id) }

    /** Calendriers masqués par le filtre. Par défaut, tous sont affichés. */
    val hiddenCalendars: Flow<Set<String>> = flow {
        current()
        emitAll(state.map { it.hiddenCalendars }.distinctUntilChanged())
    }

    suspend fun setHiddenCalendars(ids: Set<String>) = edit { it.copy(hiddenCalendars = ids) }

    /** Changement de famille : famille mémorisée et filtre (propre à ses calendriers) effacés. */
    suspend fun clearFamily() = edit { Stored() }

    suspend fun clear() = edit { Stored() }

    private suspend fun current(): Stored = mutex.withLock { load() }

    private suspend fun edit(change: (Stored) -> Stored) {
        mutex.withLock {
            val updated = change(load())
            state.value = updated
            withContext(Dispatchers.IO) { write(updated) }
        }
    }

    /** Lecture du fichier au premier accès ; appelé sous [mutex]. */
    private suspend fun load(): Stored {
        if (!loaded) {
            state.value = withContext(Dispatchers.IO) { read() } ?: Stored()
            loaded = true
        }
        return state.value
    }

    private fun read(): Stored? = try {
        if (file.exists()) json.decodeFromString(Stored.serializer(), file.readText()) else null
    } catch (e: Exception) {
        AppLog.w(TAG, "lecture des préférences", e)
        null
    }

    /** Écriture atomique : un fichier à moitié écrit ne doit jamais être relu. */
    private fun write(stored: Stored) {
        try {
            file.parentFile?.mkdirs()
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(json.encodeToString(Stored.serializer(), stored))
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        } catch (e: Exception) {
            AppLog.w(TAG, "écriture des préférences", e)
        }
    }

    private companion object {
        const val TAG = "PreferencesStore"
    }
}
