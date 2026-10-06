package com.familyplanner

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.compose.rememberNavController
import com.familyplanner.navigation.FamilyPlannerNavHost
import com.familyplanner.navigation.NavigationIntent
import com.familyplanner.navigation.NavigationViewModel
import com.familyplanner.navigation.Routes
import com.familyplanner.ui.theme.FamilyPlannerTheme
import dagger.hilt.android.AndroidEntryPoint

/**
 * MainActivity — Point d'entrée unique de FamilyPlanner.
 *
 * ## Rôle
 * - Héberge le NavHostController partagé entre tous les écrans.
 * - Écoute [NavigationViewModel.navigationIntent] pour décider de la route
 *   post-authentification (setup vs. calendar).
 * - Délègue tout le contenu visuel à [FamilyPlannerNavHost].
 *
 * ## Architecture de navigation
 * ```
 * MainActivity
 *   └── NavHostController
 *         └── FamilyPlannerNavHost
 *               ├── AuthScreen          (route: "auth")
 *               ├── SetupWizardScreen   (route: "setup/{userId}/{displayName}/{email}")
 *               ├── MonthlyCalendarScreen (route: "calendar")
 *               ├── AdminScreen         (route: "admin")
 *               │     ├── UserManagementScreen    ("admin/users")
 *               │     ├── CalendarManagementScreen ("admin/calendars")
 *               │     ├── EventTypeManagementScreen ("admin/event_types/{userId}")
 *               │     └── HolidayManagementScreen  ("admin/holidays/{userId}")
 *               ├── WeekSummaryScreen   (route: "summary")
 *               └── ...
 * ```
 *
 * ## Flux de navigation post-auth
 * 1. AuthScreen émet le callback `onAuthenticated(user, isAdmin)`.
 * 2. [NavigationViewModel.decideNavigation] vérifie [ConfigRepository.isFirstLaunch].
 * 3. Résultat :
 *    - Admin + premier lancement → navigate vers `setup/{...}`
 *    - Sinon → navigate vers `calendar`
 * 4. Dans les deux cas, la back-stack est vidée jusqu'à `auth` (inclusive) :
 *    l'utilisateur ne peut pas revenir à l'écran de connexion avec Back.
 *
 * ## Gestion du bouton Back
 * - Sur `auth`    : quitte l'application (start destination).
 * - Sur `setup`   : désactivé (popUpTo auth inclusive lors de la navigation entrante).
 * - Sur `calendar`: quitte l'application (popUpTo auth inclusive lors de la navigation entrante).
 * - Sur `admin`   : retour vers `calendar`.
 * - Sur sous-écrans admin : retour vers `admin`.
 * - Sur `summary` : retour vers `calendar`.
 *
 * @see FamilyPlannerNavHost
 * @see NavigationViewModel
 */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    /** ViewModel de navigation — persiste lors des changements de configuration. */
    private val navigationViewModel: NavigationViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        // Bord à bord sur toutes les versions (imposé par Android à partir de targetSdk 35)
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContent {
            FamilyPlannerTheme {

                // NavController partagé entre tous les écrans
                val navController = rememberNavController()

                // Observer les intentions de navigation post-auth
                val navigationIntent by navigationViewModel.navigationIntent.collectAsState()

                LaunchedEffect(navigationIntent) {
                    when (val intent = navigationIntent) {

                        is NavigationIntent.GoToSetup -> {
                            // Admin + premier lancement → SetupWizard
                            navController.navigate(Routes.setup(intent.adminUser)) {
                                // Vide la back-stack : impossible de revenir à l'auth
                                popUpTo(Routes.AUTH) { inclusive = true }
                            }
                            navigationViewModel.resetIntent()
                        }

                        is NavigationIntent.GoToCalendar -> {
                            // Utilisateur connu → Calendrier
                            navController.navigate(Routes.CALENDAR) {
                                // Vide la back-stack : impossible de revenir à l'auth
                                popUpTo(Routes.AUTH) { inclusive = true }
                            }
                            navigationViewModel.resetIntent()
                        }

                        NavigationIntent.Idle -> {
                            // Aucune navigation à déclencher
                        }
                    }
                }

                // Graphe de navigation complet
                // AuthScreen est le start destination par défaut (voir Routes.AUTH)
                FamilyPlannerNavHost(
                    navController = navController,
                    onAuthenticatedCallback = { user, isAdmin ->
                        // Délègue la décision de navigation au ViewModel
                        navigationViewModel.decideNavigation(user, isAdmin)
                    }
                )
            }
        }
    }
}
