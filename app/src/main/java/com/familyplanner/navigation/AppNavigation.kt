package com.familyplanner.navigation

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.familyplanner.data.session.AuthState
import com.familyplanner.ui.admin.SetupWizardScreen
import com.familyplanner.ui.auth.AuthScreen
import com.familyplanner.ui.auth.AuthViewModel
import com.familyplanner.ui.auth.ChooseFamilyScreen
import com.familyplanner.ui.auth.JoinOrCreateScreen
import com.familyplanner.ui.auth.SetupInProgressScreen
import com.familyplanner.ui.auth.WaitingInvitationScreen
import com.familyplanner.ui.common.LoadingBox

/**
 * Choix de l'écran selon l'état de la session (§8.1). La navigation entre écrans de l'application
 * ne commence qu'une fois la famille prête ([MainNavHost]).
 */
@Composable
fun AppRoot(authViewModel: AuthViewModel = hiltViewModel()) {
    val state by authViewModel.state.collectAsState()
    val join by authViewModel.join.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(Unit) { authViewModel.start(context) }

    val consentLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        authViewModel.onConsentResult(result.data)
    }

    when (val current = state) {
        AuthState.Loading -> LoadingBox("Connexion…")
        AuthState.Idle -> AuthScreen(errorMessage = null, onSignIn = { authViewModel.signIn(context) }, onRetry = null)
        is AuthState.Error -> AuthScreen(
            errorMessage = current.message,
            onSignIn = { authViewModel.signIn(context) },
            onRetry = if (current.retryable) ({ authViewModel.retry() }) else null
        )
        is AuthState.NeedsCalendarPermission -> {
            LaunchedEffect(current) {
                consentLauncher.launch(IntentSenderRequest.Builder(current.pendingIntent.intentSender).build())
            }
            LoadingBox("Autorisation d'accès à Google Agenda…")
        }
        is AuthState.NoFamily -> JoinOrCreateScreen(
            email = current.email,
            state = join,
            onSearch = authViewModel::searchFamily,
            onJoinWithCode = authViewModel::joinWithCode,
            onRequestCreate = authViewModel::requestCreate,
            onConfirmCreate = authViewModel::confirmCreate,
            onJoinExisting = authViewModel::joinExisting,
            onDismissWarning = authViewModel::dismissCreateWarning,
            onSignOut = authViewModel::signOut
        )
        is AuthState.ChooseFamily -> ChooseFamilyScreen(
            candidates = current.candidates,
            myEmail = authViewModel.email,
            onChoose = authViewModel::chooseFamily,
            onDecline = authViewModel::declineFamilies,
            onSignOut = authViewModel::signOut
        )
        is AuthState.WaitingInvitation -> WaitingInvitationScreen(current.email, authViewModel::checkAgain, authViewModel::signOut)
        is AuthState.SetupIncomplete ->
            if (current.isAdmin) SetupWizardScreen()
            else SetupInProgressScreen(authViewModel::checkAgain, authViewModel::signOut)
        is AuthState.Ready -> MainNavHost(onSignOut = authViewModel::signOut, onSwitchFamily = authViewModel::switchFamily)
    }
}
