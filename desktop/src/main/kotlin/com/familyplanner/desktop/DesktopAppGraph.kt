package com.familyplanner.desktop

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.familyplanner.data.cache.LocalCacheManager
import com.familyplanner.data.google.ApiCallExecutor
import com.familyplanner.data.holidays.SchoolHolidaysSource
import com.familyplanner.data.planning.PlanningStore
import com.familyplanner.data.repository.AuthService
import com.familyplanner.data.repository.BatchOperationsRepository
import com.familyplanner.data.repository.ConfigRepository
import com.familyplanner.data.repository.ConfigRepositoryImpl
import com.familyplanner.data.repository.FamilyAdminService
import com.familyplanner.data.repository.GoogleCalendarRepository
import com.familyplanner.data.repository.GoogleCalendarRepositoryImpl
import com.familyplanner.data.session.DesktopConnectivity
import com.familyplanner.data.session.DeviceConnectivity
import com.familyplanner.data.session.NetworkMonitor
import com.familyplanner.data.session.PreferencesStore
import com.familyplanner.data.session.SessionManager
import com.familyplanner.di.AccessTokenHolder
import com.familyplanner.di.BearerTokenInitializer
import com.familyplanner.ui.admin.AdminViewModel
import com.familyplanner.ui.admin.EventTypeViewModel
import com.familyplanner.ui.admin.SetupWizardViewModel
import com.familyplanner.ui.auth.AuthViewModel
import com.familyplanner.ui.calendar.MonthlyCalendarViewModel
import com.familyplanner.ui.day.DaySheetViewModel
import com.familyplanner.ui.summary.WeekSummaryViewModel
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.json.gson.GsonFactory
import com.google.api.services.calendar.Calendar
import dagger.Lazy
import kotlinx.coroutines.Dispatchers
import java.io.File

/**
 * Graphe des dépendances du bureau, équivalent du module Hilt d'Android (di/AppModule.kt) : mêmes
 * classes, mêmes singletons, construits à la première utilisation.
 */
class DesktopAppGraph(
    dataDir: File,
    oauth: OAuthClient,
    connectivity: DeviceConnectivity = DesktopConnectivity()
) {
    val tokenHolder = AccessTokenHolder()
    val auth by lazy { AuthService(tokenHolder, oauth) }

    /** Client Google Calendar unique ; le token est lu à chaque requête. */
    private val calendarService: Lazy<Calendar> = daggerLazy {
        Calendar.Builder(NetHttpTransport(), GsonFactory.getDefaultInstance(), BearerTokenInitializer(tokenHolder))
            .setApplicationName("FamilyPlanner")
            .build()
    }
    private val executor by lazy { ApiCallExecutor(auth, Dispatchers.IO) }

    val calendarRepository: GoogleCalendarRepository by lazy { GoogleCalendarRepositoryImpl(calendarService, executor) }
    val configRepository: ConfigRepository by lazy { ConfigRepositoryImpl(calendarService, executor, calendarRepository) }
    val cache by lazy { LocalCacheManager(daggerLazy { File(dataDir, "cache") }) }
    val preferences by lazy { PreferencesStore(File(dataDir, "preferences.json")) }
    val planningStore by lazy { PlanningStore(calendarRepository, cache) }
    private val familyAdmin by lazy { FamilyAdminService(calendarRepository, configRepository, SchoolHolidaysSource()) }
    private val batch by lazy { BatchOperationsRepository(calendarRepository) }

    val session by lazy {
        SessionManager(connectivity, auth, configRepository, calendarRepository, preferences, cache, planningStore)
    }
    val networkMonitor by lazy { NetworkMonitor(session, cache, connectivity) }

    /** Un initialiseur par ViewModel annoté `@HiltViewModel` (vérifié par un test). */
    val viewModelFactory: ViewModelProvider.Factory = viewModelFactory {
        initializer { AuthViewModel(session) }
        initializer { MonthlyCalendarViewModel(session, planningStore, preferences, batch) }
        initializer { DaySheetViewModel(session, planningStore, calendarRepository) }
        initializer { WeekSummaryViewModel(session, preferences, planningStore) }
        initializer { AdminViewModel(session, familyAdmin, configRepository, calendarRepository) }
        initializer { EventTypeViewModel(session, configRepository, calendarRepository, batch) }
        initializer { SetupWizardViewModel(session, configRepository, familyAdmin, preferences) }
    }

    companion object {
        /** Graphe de l'application : client OAuth du build, données dans le dossier de l'utilisateur. */
        fun create(): DesktopAppGraph {
            val dataDir = appDataDir()
            return DesktopAppGraph(dataDir, GoogleOAuthClient(DesktopBuildConfig.CLIENT_ID, DesktopBuildConfig.CLIENT_SECRET, dataDir))
        }
    }
}

/** `dagger.Lazy` mémorisé, comme celui que fournit Hilt. */
private fun <T> daggerLazy(create: () -> T): Lazy<T> {
    val value by lazy(create)
    return Lazy { value }
}

val LocalViewModelFactory = staticCompositionLocalOf<ViewModelProvider.Factory> {
    error("Aucune fabrique de ViewModels fournie (voir DesktopApp)")
}

/**
 * Dossier des données de l'utilisateur : `%LOCALAPPDATA%\FamilyPlanner` sous Windows,
 * `~/Library/Application Support/FamilyPlanner` sous macOS, `~/.local/share/familyplanner` ailleurs.
 */
fun appDataDir(
    osName: String = System.getProperty("os.name"),
    env: (String) -> String? = System::getenv,
    home: String = System.getProperty("user.home")
): File {
    val os = osName.lowercase()
    return when {
        os.startsWith("windows") -> File(env("LOCALAPPDATA") ?: "$home\\AppData\\Local", "FamilyPlanner")
        os.startsWith("mac") -> File(home, "Library/Application Support/FamilyPlanner")
        else -> File(env("XDG_DATA_HOME") ?: "$home/.local/share", "familyplanner")
    }
}
