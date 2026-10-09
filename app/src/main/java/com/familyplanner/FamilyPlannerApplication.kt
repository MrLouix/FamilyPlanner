package com.familyplanner

import android.app.Application
import com.google.api.client.http.HttpTransport
import com.familyplanner.data.session.NetworkMonitor
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject
import java.util.logging.Level
import java.util.logging.Logger

/**
 * FamilyPlannerApplication — Classe Application Hilt pour FamilyPlanner.
 *
 * Annotée avec [@HiltAndroidApp] pour initialiser le graphe de dépendances Hilt.
 * Doit être déclarée dans AndroidManifest.xml avec `android:name=".FamilyPlannerApplication"`.
 *
 * ## Exemple AndroidManifest.xml
 * ```xml
 * <application
 *     android:name=".FamilyPlannerApplication"
 *     ...>
 * ```
 */
@HiltAndroidApp
class FamilyPlannerApplication : Application() {

    /**
     * Différé : construire [NetworkMonitor] instancie toute la chaîne (session, dépôts, client
     * Google). Fait dans `onCreate`, cela retardait la première image d'environ une seconde.
     */
    @Inject
    lateinit var networkMonitor: Lazy<NetworkMonitor>

    /**
     * Garde une référence forte : java.util.logging ne retient les loggers que par référence
     * faible, et le niveau configuré serait perdu si le logger était collecté.
     */
    private var httpTransportLogger: Logger? = null

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) enableHttpTrace()
        // Hors du thread principal : le graphe est construit pendant que la première image s'affiche.
        CoroutineScope(Dispatchers.Default).launch { networkMonitor.get().start() }
    }

    /**
     * Trace HTTP du client Google (build debug uniquement) : chaque requête, chaque code de
     * réponse et le corps des erreurs. L'en-tête `Authorization` reste masqué tant que le
     * niveau n'est pas `ALL`.
     *
     * Pour voir la trace : `adb shell setprop log.tag.HttpTransport DEBUG`
     * (voir docs/PLAN_VERIFICATION.md, étape 1).
     */
    private fun enableHttpTrace() {
        httpTransportLogger = Logger.getLogger(HttpTransport::class.java.name).apply {
            level = Level.CONFIG
        }
    }
}
