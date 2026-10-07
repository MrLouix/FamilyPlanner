package com.familyplanner.ui.calendar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.familyplanner.ui.auth.AuthViewModel
import com.familyplanner.data.session.AuthState
import com.familyplanner.ui.common.MessageBox

/** Écran provisoire de l'étape 2 : la vue mensuelle arrive à l'étape 3. */
@Composable
fun HomeScreen(onSignOut: () -> Unit, authViewModel: AuthViewModel = hiltViewModel()) {
    val state by authViewModel.state.collectAsState()
    val session = (state as? AuthState.Ready)?.session ?: return
    MessageBox(
        message = "Bonjour ${session.user.displayName}. ${if (session.isAdmin) "Administrateur. " else ""}" +
            "${session.access.size} calendrier(s) accessible(s).",
        actionLabel = "Se déconnecter",
        onAction = onSignOut
    )
}
