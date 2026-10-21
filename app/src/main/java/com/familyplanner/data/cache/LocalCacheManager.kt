package com.familyplanner.data.cache

import com.familyplanner.AppLog
import com.familyplanner.data.model.AppConfig
import com.familyplanner.data.model.AppEvent
import com.familyplanner.data.model.Holiday
import com.familyplanner.data.model.Session
import com.familyplanner.data.session.OfflineSessionSource
import dagger.Lazy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Qualifier
import javax.inject.Singleton

/** Saisies et jours fériés d'un mois, avec l'heure du dernier chargement réussi. */
@Serializable
data class CachedMonth(
    val month: String,                              // « 2026-10 »
    val loadedAtEpochMs: Long,
    val events: Map<String, List<AppEvent>>,        // googleCalendarId → saisies
    val holidays: List<Holiday>,
    val lastViewedEpochMs: Long = loadedAtEpochMs
)

/** Dossier du cache local, fourni par la plateforme. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class CacheDir

/** Cache des mois, séparé pour pouvoir le remplacer dans les tests. */
interface MonthCache {
    suspend fun saveMonth(month: YearMonth, events: Map<String, List<AppEvent>>, holidays: List<Holiday>)
    suspend fun loadMonth(month: YearMonth): CachedMonth?
}

@Serializable
private data class CachedSession(val config: AppConfig, val session: Session, val savedAtEpochMs: Long)

/**
 * Cache JSON pour l'affichage hors ligne (§11). Il ne fait jamais foi : il n'est lu que si Google
 * est injoignable.
 *
 * Rétention : un mois non consulté depuis 30 jours est purgé ; le mois courant et le suivant sont
 * toujours conservés.
 */
@Singleton
class LocalCacheManager @Inject constructor(
    @CacheDir private val baseDir: Lazy<File>
) : OfflineSessionSource, MonthCache {

    /** Créé au premier accès, toujours depuis [io] : aucun accès disque sur le thread principal. */
    private val dir by lazy { baseDir.get().apply { mkdirs() } }
    private val json = Json { ignoreUnknownKeys = true }

    private fun monthFile(month: YearMonth) = File(dir, "month-$month.json")
    private val sessionFile get() = File(dir, "session.json")

    override suspend fun saveMonth(month: YearMonth, events: Map<String, List<AppEvent>>, holidays: List<Holiday>) =
        io {
            val now = System.currentTimeMillis()
            write(monthFile(month), json.encodeToString(CachedMonth.serializer(), CachedMonth(month.toString(), now, events, holidays)))
        }

    override suspend fun loadMonth(month: YearMonth): CachedMonth? = io {
        val file = monthFile(month)
        read(file)?.let { json.decodeFromString(CachedMonth.serializer(), it) }?.also {
            // Consultation : repousse la purge
            write(file, json.encodeToString(CachedMonth.serializer(), it.copy(lastViewedEpochMs = System.currentTimeMillis())))
        }
    }

    suspend fun purge(today: YearMonth = YearMonth.now()) = io {
        val keep = setOf(today, today.plusMonths(1)).map { monthFile(it).name }.toSet()
        val limit = System.currentTimeMillis() - RETENTION_MS
        dir.listFiles { f -> f.name.startsWith("month-") && f.name !in keep }?.forEach { file ->
            val cached = read(file)?.let { runCatching { json.decodeFromString(CachedMonth.serializer(), it) }.getOrNull() }
            if (cached == null || cached.lastViewedEpochMs < limit) file.delete()
        }
    }

    override suspend fun saveSession(config: AppConfig, session: Session) = io {
        write(sessionFile, json.encodeToString(CachedSession.serializer(), CachedSession(config, session, System.currentTimeMillis())))
    }

    override suspend fun loadSession(): Pair<AppConfig, Session>? = io {
        read(sessionFile)?.let { json.decodeFromString(CachedSession.serializer(), it) }?.let { it.config to it.session }
    }

    override suspend fun clear() = io {
        dir.listFiles()?.forEach { it.delete() }
        Unit
    }

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    /** Écriture atomique : un fichier à moitié écrit ne doit jamais être relu. */
    private fun write(file: File, content: String) {
        try {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(content)
            if (!tmp.renameTo(file)) {
                file.delete()
                tmp.renameTo(file)
            }
        } catch (e: Exception) {
            AppLog.w(TAG, "écriture du cache ${file.name}", e)
        }
    }

    private fun read(file: File): String? = try {
        if (file.exists()) file.readText() else null
    } catch (e: Exception) {
        AppLog.w(TAG, "lecture du cache ${file.name}", e)
        null
    }

    private companion object {
        const val TAG = "LocalCacheManager"
        const val RETENTION_MS = 30L * 24 * 3600 * 1000
    }
}
