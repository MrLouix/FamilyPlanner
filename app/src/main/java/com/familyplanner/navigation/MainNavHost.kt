package com.familyplanner.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import com.familyplanner.ui.admin.AdminRoutes
import com.familyplanner.ui.admin.AdminScreen
import com.familyplanner.ui.admin.AdminViewModel
import com.familyplanner.ui.admin.CalendarManagementScreen
import com.familyplanner.ui.admin.EventTypeManagementScreen
import com.familyplanner.ui.admin.HolidayManagementScreen
import com.familyplanner.ui.admin.UserManagementScreen
import com.familyplanner.ui.calendar.MonthlyCalendarScreen
import com.familyplanner.ui.summary.WeekSummaryScreen

object Routes {
    const val CALENDAR = "calendar"
    const val SUMMARY = "summary"
}

/** Navigation de l'application, une fois la famille prête. */
@Composable
fun MainNavHost(onSignOut: () -> Unit, onSwitchFamily: () -> Unit) {
    val navController = rememberNavController()
    NavHost(navController, startDestination = Routes.CALENDAR) {
        composable(Routes.CALENDAR) {
            MonthlyCalendarScreen(
                onOpenAdmin = { navController.navigate(AdminRoutes.GRAPH) },
                onOpenSummary = { navController.navigate(Routes.SUMMARY) },
                onSignOut = onSignOut,
                onSwitchFamily = onSwitchFamily
            )
        }
        composable(Routes.SUMMARY) {
            WeekSummaryScreen(onBack = { navController.popBackStack() })
        }
        // Administration : le bouton n'est montré qu'aux admins (§9.5), et Google refuse de toute
        // façon les écritures d'un non-admin. Un seul ViewModel pour tout le graphe.
        navigation(startDestination = AdminRoutes.HOME, route = AdminRoutes.GRAPH) {
            composable(AdminRoutes.HOME) { entry ->
                AdminScreen(adminViewModel(entry, navController), onBack = { navController.popBackStack() }) { navController.navigate(it) }
            }
            composable(AdminRoutes.MEMBERS) { entry ->
                UserManagementScreen(adminViewModel(entry, navController), onBack = { navController.popBackStack() })
            }
            composable(AdminRoutes.CALENDARS) { entry ->
                CalendarManagementScreen(adminViewModel(entry, navController), onBack = { navController.popBackStack() })
            }
            composable(AdminRoutes.TYPES) {
                EventTypeManagementScreen(onBack = { navController.popBackStack() })
            }
            composable(AdminRoutes.HOLIDAYS) { entry ->
                HolidayManagementScreen(adminViewModel(entry, navController), onBack = { navController.popBackStack() })
            }
        }
    }
}

@Composable
private fun adminViewModel(entry: NavBackStackEntry, navController: NavController): AdminViewModel {
    val parent = remember(entry) { navController.getBackStackEntry(AdminRoutes.GRAPH) }
    return hiltViewModel(parent)
}
