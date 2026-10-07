package com.familyplanner.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.familyplanner.ui.calendar.MonthlyCalendarScreen

object Routes {
    const val CALENDAR = "calendar"
}

/** Navigation de l'application, une fois la famille prête. */
@Composable
fun MainNavHost(onSignOut: () -> Unit) {
    val navController = rememberNavController()
    NavHost(navController, startDestination = Routes.CALENDAR) {
        composable(Routes.CALENDAR) {
            MonthlyCalendarScreen(onOpenAdmin = {}, onOpenSummary = {}, onSignOut = onSignOut)
        }
    }
}
