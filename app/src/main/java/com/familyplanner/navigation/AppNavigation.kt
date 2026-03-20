package com.familyplanner.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.familyplanner.data.model.AppUser
import com.familyplanner.ui.admin.AdminScreen
import com.familyplanner.ui.admin.CalendarManagementScreen
import com.familyplanner.ui.admin.EventTypeManagementScreen
import com.familyplanner.ui.admin.HolidayManagementScreen
import com.familyplanner.ui.admin.SetupWizardScreen
import com.familyplanner.ui.admin.UserManagementScreen
import com.familyplanner.ui.auth.AuthScreen
import com.familyplanner.ui.calendar.MonthlyCalendarScreen
import com.familyplanner.ui.summary.WeekSummaryScreen

// =============================================================================
// Routes — constantes de navigation
// =============================================================================

/**
 * Définition de toutes les routes de navigation de FamilyPlanner.
 *
 * ## Hiérarchie des routes
 * ```
 * "auth"
 *   └─► "setup/{userId}/{displayName}/{email}"  (admin + premier lancement)
 *   └─► "calendar"                              (utilisateur connu)
 *        ├─► "admin"
 *        │     ├─► "admin/users"
 *        │     ├─► "admin/calendars"
 *        │     ├─► "admin/event_types/{userId}"
 *        │     └─► "admin/holidays/{userId}"
 *        └─► "summary"
 * ```
 *
 * ## Convention de nommage
 * Les routes sont des constantes `String` pour éviter les typos et faciliter
 * les tests. Les routes avec arguments utilisent la syntaxe `{argName}` de
 * Navigation Compose.
 */
object Routes {

    /** Écran d'authentification Google — destination de départ de l'application. */
    const val AUTH = "auth"

    /**
     * Assistant de configuration initiale (admin, premier lancement uniquement).
     *
     * Arguments :
     * - `{userId}`      : String — ID unique de l'admin
     * - `{displayName}` : String — Nom affiché (URL-encodé avec UTF-8)
     * - `{email}`       : String — Email Google (URL-encodé avec UTF-8)
     */
    const val SETUP = "setup/{userId}/{displayName}/{email}"

    /** Calendrier mensuel — écran principal de l'application. */
    const val CALENDAR = "calendar"

    /** Tableau de bord d'administration. */
    const val ADMIN = "admin"

    /** Gestion des utilisateurs (sous-écran de [ADMIN]). */
    const val ADMIN_USERS = "admin/users"

    /** Gestion des agendas Google (sous-écran de [ADMIN]). */
    const val ADMIN_CALENDARS = "admin/calendars"

    /**
     * Gestion des types de journée (sous-écran de [ADMIN]).
     * Argument : `{userId}` — ID de l'utilisateur courant
     */
    const val ADMIN_EVENT_TYPES = "admin/event_types/{userId}"

    /**
     * Gestion des jours fériés (sous-écran de [ADMIN]).
     * Argument : `{userId}` — ID de l'utilisateur courant
     */
    const val ADMIN_HOLIDAYS = "admin/holidays/{userId}"

    /** Résumé hebdomadaire. */
    const val SUMMARY = "summary"

    // -------------------------------------------------------------------------
    // Helpers — construction des routes avec arguments réels
    // -------------------------------------------------------------------------

    /**
     * Construit la route SETUP avec les données de l'admin.
     *
     * Encode le nom et l'email en UTF-8 pour éviter les caractères spéciaux
     * dans l'URL de navigation.
     */
    fun setup(user: AppUser): String {
        val encodedName  = java.net.URLEncoder.encode(user.displayName, "UTF-8")
        val encodedEmail = java.net.URLEncoder.encode(user.googleEmail, "UTF-8")
        return "setup/${user.userId}/$encodedName/$encodedEmail"
    }

    /** Construit la route ADMIN_EVENT_TYPES avec l'ID utilisateur. */
    fun adminEventTypes(userId: String) = "admin/event_types/$userId"

    /** Construit la route ADMIN_HOLIDAYS avec l'ID utilisateur. */
    fun adminHolidays(userId: String) = "admin/holidays/$userId"
}

// =============================================================================
// FamilyPlannerNavHost — Graphe de navigation principal
// =============================================================================

/**
 * FamilyPlannerNavHost — Graphe de navigation complet de FamilyPlanner.
 *
 * ## Flux de navigation
 *
 * ### Authentification → post-auth
 * ```
 * [auth]
 *   ──(via onAuthenticatedCallback)──► NavigationViewModel.decideNavigation()
 *         ├── isAdmin + isFirstLaunch → navigate("setup/...") { popUpTo(auth) { inclusive=true } }
 *         └── sinon                  → navigate("calendar")   { popUpTo(auth) { inclusive=true } }
 * ```
 *
 * ### Navigation admin
 * ```
 * [calendar] ──► [admin] ──► [admin/users]
 *                       ──► [admin/calendars]
 *                       ──► [admin/event_types/{userId}]
 *                       ──► [admin/holidays/{userId}]
 * [calendar] ──► [summary]
 * ```
 *
 * ## Gestion du bouton Back
 * | Écran courant      | Comportement Back          |
 * |--------------------|----------------------------|
 * | `auth`             | Quitte l'app (start dest.) |
 * | `setup`            | Désactivé (pile vidée)     |
 * | `calendar`         | Quitte l'app (pile vidée)  |
 * | `admin`            | Retour → `calendar`        |
 * | `admin/users`      | Retour → `admin`           |
 * | `admin/calendars`  | Retour → `admin`           |
 * | `admin/event_types`| Retour → `admin`           |
 * | `admin/holidays`   | Retour → `admin`           |
 * | `summary`          | Retour → `calendar`        |
 *
 * @param navController              Le [NavHostController] créé dans MainActivity.
 * @param startDestination           Destination de départ (par défaut [Routes.AUTH]).
 * @param onAuthenticatedCallback    Callback déclenché par AuthScreen lors d'une
 *                                   connexion réussie. Reçoit (user, isAdmin).
 *                                   Doit appeler [NavigationViewModel.decideNavigation].
 */
@Composable
fun FamilyPlannerNavHost(
    navController: NavHostController,
    startDestination: String = Routes.AUTH,
    onAuthenticatedCallback: (user: AppUser, isAdmin: Boolean) -> Unit = { _, _ -> }
) {
    NavHost(
        navController    = navController,
        startDestination = startDestination
    ) {

        // =====================================================================
        // AUTH — Écran de connexion Google
        // =====================================================================
        composable(route = Routes.AUTH) {
            AuthScreen(
                onAuthenticated = { user, isAdmin ->
                    // Délègue la décision de navigation à MainActivity/NavigationViewModel.
                    // La navigation réelle est déclenchée par LaunchedEffect dans MainActivity
                    // en observant navigationIntent.
                    onAuthenticatedCallback(user, isAdmin)
                }
            )
        }

        // =====================================================================
        // SETUP — Assistant de configuration initiale
        // =====================================================================
        composable(
            route     = Routes.SETUP,
            arguments = listOf(
                navArgument("userId")      { type = NavType.StringType },
                navArgument("displayName") { type = NavType.StringType },
                navArgument("email")       { type = NavType.StringType }
            )
        ) { backStackEntry ->
            val userId = backStackEntry.arguments?.getString("userId").orEmpty()
            val displayName = java.net.URLDecoder.decode(
                backStackEntry.arguments?.getString("displayName").orEmpty(), "UTF-8"
            )
            val email = java.net.URLDecoder.decode(
                backStackEntry.arguments?.getString("email").orEmpty(), "UTF-8"
            )

            SetupWizardScreen(
                adminUser       = AppUser(
                    userId      = userId,
                    displayName = displayName,
                    googleEmail = email,
                    isAdmin     = true
                ),
                onSetupComplete = {
                    // Setup terminé → Calendrier, pile complètement vidée
                    navController.navigate(Routes.CALENDAR) {
                        popUpTo(Routes.AUTH) { inclusive = true }
                    }
                }
            )
        }

        // =====================================================================
        // CALENDAR — Calendrier mensuel (écran principal)
        // =====================================================================
        composable(route = Routes.CALENDAR) {
            MonthlyCalendarScreen(
                onNavigateToAdmin       = {
                    navController.navigate(Routes.ADMIN)
                },
                onNavigateToWeekSummary = {
                    navController.navigate(Routes.SUMMARY)
                }
            )
        }

        // =====================================================================
        // ADMIN — Tableau de bord d'administration
        // =====================================================================
        composable(route = Routes.ADMIN) {
            AdminScreen(
                onNavigateBack         = { navController.popBackStack() },
                onNavigateToUsers      = { navController.navigate(Routes.ADMIN_USERS) },
                onNavigateToCalendars  = { navController.navigate(Routes.ADMIN_CALENDARS) },
                onNavigateToEventTypes = {
                    // TODO : passer le userId réel de l'utilisateur connecté
                    // Pour l'instant on passe "current" comme placeholder
                    // À enrichir quand un UserSessionViewModel sera disponible
                    navController.navigate(Routes.adminEventTypes("current"))
                },
                onNavigateToHolidays   = {
                    navController.navigate(Routes.adminHolidays("current"))
                }
            )
        }

        // =====================================================================
        // ADMIN/USERS — Gestion des utilisateurs
        // =====================================================================
        composable(route = Routes.ADMIN_USERS) {
            UserManagementScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }

        // =====================================================================
        // ADMIN/CALENDARS — Gestion des agendas
        // =====================================================================
        composable(route = Routes.ADMIN_CALENDARS) {
            CalendarManagementScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }

        // =====================================================================
        // ADMIN/EVENT_TYPES/{userId} — Gestion des types de journée
        // =====================================================================
        composable(
            route     = Routes.ADMIN_EVENT_TYPES,
            arguments = listOf(navArgument("userId") { type = NavType.StringType })
        ) { backStackEntry ->
            val userId = backStackEntry.arguments?.getString("userId").orEmpty()
            EventTypeManagementScreen(
                currentUserId  = userId,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        // =====================================================================
        // ADMIN/HOLIDAYS/{userId} — Gestion des jours fériés
        // =====================================================================
        composable(
            route     = Routes.ADMIN_HOLIDAYS,
            arguments = listOf(navArgument("userId") { type = NavType.StringType })
        ) { backStackEntry ->
            val userId = backStackEntry.arguments?.getString("userId").orEmpty()
            HolidayManagementScreen(
                currentUserId  = userId,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        // =====================================================================
        // SUMMARY — Résumé hebdomadaire
        // =====================================================================
        composable(route = Routes.SUMMARY) {
            WeekSummaryScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }
    }
}
