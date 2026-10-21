package com.familyplanner.data.session

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import com.familyplanner.data.cache.LocalCacheManager
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * État du réseau (§11) : perte → passage en lecture seule ; retour → rechargement automatique et
 * retrait du bandeau.
 */
@Singleton
class NetworkMonitor @Inject constructor(
    @ApplicationContext context: Context,
    private val session: SessionManager,
    private val cache: LocalCacheManager
) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val _online = MutableStateFlow(currentlyOnline())
    val online: StateFlow<Boolean> = _online.asStateFlow()

    private var started = false

    fun start() {
        if (started) return
        started = true
        connectivity.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { _online.value = currentlyOnline() }
            override fun onLost(network: Network) { _online.value = currentlyOnline() }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { _online.value = currentlyOnline() }
        })
        scope.launch {
            online.drop(1).distinctUntilChanged().collect { isOnline ->
                if (isOnline) session.goOnline() else session.goOffline()
            }
        }
        scope.launch { cache.purge() }
    }

    private fun currentlyOnline(): Boolean = isOnline(connectivity)
}

/** Réseau disponible et validé par Android. */
fun isOnline(connectivity: ConnectivityManager): Boolean {
    val caps = connectivity.getNetworkCapabilities(connectivity.activeNetwork) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
}

/** Réseau au démarrage, lu auprès d'Android. */
class AndroidDeviceConnectivity @Inject constructor(
    @ApplicationContext private val context: Context
) : DeviceConnectivity {
    override suspend fun isOnline(): Boolean = isOnline(context.getSystemService(ConnectivityManager::class.java))
}
