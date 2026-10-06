package com.familyplanner

import android.app.Application
import com.google.api.client.http.HttpTransport
import dagger.hilt.android.HiltAndroidApp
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
     * Garde une référence forte : java.util.logging ne retient les loggers que par référence
     * faible, et le niveau configuré serait perdu si le logger était collecté.
     */
    private var httpTransportLogger: Logger? = null

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) enableHttpTrace()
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
