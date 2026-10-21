package com.familyplanner.data.session

import com.familyplanner.data.cache.LocalCacheManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * État du réseau (§11), même rôle que la version Android : perte → lecture seule ; retour →
 * rechargement automatique. Le poste n'annonce pas ses changements de réseau : Google est sondé
 * à intervalle régulier.
 */
class NetworkMonitor(
    private val session: SessionManager,
    private val cache: LocalCacheManager,
    private val connectivity: DeviceConnectivity,
    private val intervalMs: Long = 15_000L
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _online = MutableStateFlow(true)
    val online: StateFlow<Boolean> = _online.asStateFlow()

    private var started = false

    fun start() {
        if (started) return
        started = true
        scope.launch {
            while (true) {
                _online.value = connectivity.isOnline()
                delay(intervalMs)
            }
        }
        scope.launch {
            online.drop(1).distinctUntilChanged().collect { isOnline ->
                if (isOnline) session.goOnline() else session.goOffline()
            }
        }
        scope.launch { cache.purge() }
    }
}

/** Accès à Google : une requête légère (réponse vide « 204 »), sans authentification. */
class DesktopConnectivity(
    private val probe: suspend () -> Boolean = ::probeGoogle
) : DeviceConnectivity {
    override suspend fun isOnline(): Boolean = probe()
}

private val probeClient: HttpClient by lazy {
    HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build()
}

private suspend fun probeGoogle(): Boolean = withContext(Dispatchers.IO) {
    try {
        val request = HttpRequest.newBuilder(URI("https://www.google.com/generate_204"))
            .timeout(Duration.ofSeconds(4))
            .build()
        probeClient.send(request, HttpResponse.BodyHandlers.discarding()).statusCode() in 200..399
    } catch (e: InterruptedException) {
        throw e
    } catch (e: Exception) {
        false
    }
}
