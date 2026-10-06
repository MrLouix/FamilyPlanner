package com.familyplanner.ui.auth

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.familyplanner.data.model.AppUser

/**
 * AuthScreen — Écran d'authentification FamilyPlanner.
 *
 * Affiche le bon contenu selon l'état [AuthState] :
 *
 * - [AuthState.Idle]                   → Bouton "Se connecter avec Google"
 * - [AuthState.Loading]                → Indicateur de chargement
 * - [AuthState.NeedsCalendarPermission] → Demande de consentement Calendar (intent lancé auto)
 * - [AuthState.Authenticated]          → Navigation automatique (via callback)
 * - [AuthState.WaitingInvitation]      → Message "En attente d'invitation" + email
 * - [AuthState.Error]                  → Message d'erreur + bouton "Réessayer"
 *
 * @param onAuthenticated  Callback déclenché quand [AuthState.Authenticated] est atteint.
 * @param viewModel        AuthViewModel injecté par Hilt.
 */
@Composable
fun AuthScreen(
    onAuthenticated: (user: AppUser, isAdmin: Boolean) -> Unit = { _, _ -> },
    viewModel: AuthViewModel = hiltViewModel()
) {
    val authState by viewModel.authState.collectAsState()
    val context   = LocalContext.current

    // Launcher pour l'intent de consentement Google Calendar (scope OAuth2)
    val calendarPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            // L'utilisateur a accordé le scope Calendar → finaliser l'auth
            viewModel.onCalendarPermissionGranted(context)
        } else {
            // L'utilisateur a refusé → revenir à Idle avec un message
            viewModel.signOut()
        }
    }

    // Navigation automatique dès l'authentification réussie
    LaunchedEffect(authState) {
        if (authState is AuthState.Authenticated) {
            val state = authState as AuthState.Authenticated
            onAuthenticated(state.user, state.user.isAdmin)
        }
        // Lancer automatiquement l'intent de consentement Calendar si requis
        if (authState is AuthState.NeedsCalendarPermission) {
            val state = authState as AuthState.NeedsCalendarPermission
            calendarPermissionLauncher.launch(state.intent)
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        AnimatedContent(
            targetState = authState,
            modifier = Modifier.safeDrawingPadding(),   // écran sans Scaffold : insets gérés ici
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "auth_state_transition"
        ) { state ->
            when (state) {
                is AuthState.Idle -> {
                    IdleContent(onSignIn = { viewModel.signIn(context) })
                }

                is AuthState.Loading -> {
                    LoadingContent()
                }

                is AuthState.NeedsCalendarPermission -> {
                    // L'intent est lancé automatiquement via LaunchedEffect ci-dessus.
                    // Afficher un écran intermédiaire pendant l'affichage du dialogue.
                    CalendarPermissionContent()
                }

                is AuthState.Authenticated -> {
                    // Transition gérée par LaunchedEffect
                    LoadingContent()
                }

                is AuthState.WaitingInvitation -> {
                    WaitingInvitationContent(
                        email     = state.email,
                        onRetry   = { viewModel.signIn(context) },
                        onSignOut = { viewModel.signOut() }
                    )
                }

                is AuthState.Error -> {
                    ErrorContent(
                        message = state.message,
                        onRetry  = { viewModel.signIn(context) }
                    )
                }
            }
        }
    }
}

// =============================================================================
// Composants d'état
// =============================================================================

/**
 * Contenu état Idle — Bouton de connexion Google.
 */
@Composable
private fun IdleContent(
    onSignIn: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Logo / Icône de l'app
        Text(
            text = "📅",
            style = MaterialTheme.typography.displayLarge
        )

        Spacer(modifier = Modifier.height(24.dp))

        // Titre
        Text(
            text = "FamilyPlanner",
            style = MaterialTheme.typography.headlineLarge.copy(
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.primary
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Sous-titre
        Text(
            text = "Organisez vos agendas familiaux\nsans serveur, via Google Calendar.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(48.dp))

        // Bouton Google Sign-In — style Material 3
        Button(
            onClick = onSignIn,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary
            )
        ) {
            Text(
                text = "🔑  Se connecter avec Google",
                style = MaterialTheme.typography.labelLarge
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "Vos données restent dans votre Google Calendar.",
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.outline
        )
    }
}

/**
 * Contenu état NeedsCalendarPermission — Affiché pendant l'ouverture du dialogue de consentement.
 *
 * L'intent Google est lancé automatiquement. Cet écran est visible brièvement pendant
 * l'affichage du dialogue système de permissions Calendar.
 */
@Composable
private fun CalendarPermissionContent() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "🗓️",
            style = MaterialTheme.typography.displayMedium
        )

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "Autorisation Google Calendar",
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.onBackground
        )

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "FamilyPlanner a besoin d'accéder à votre Google Calendar pour synchroniser les événements familiaux.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(24.dp))

        CircularProgressIndicator(
            modifier = Modifier.size(32.dp),
            color = MaterialTheme.colorScheme.primary
        )
    }
}

/**
 * Contenu état Loading — Spinner centré.
 */
@Composable
private fun LoadingContent() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(48.dp),
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "Connexion en cours...",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Contenu état WaitingInvitation — Email affiché + instructions.
 *
 * Affiché quand l'utilisateur est authentifié Google mais absent de USER_DEF.
 * L'admin doit l'ajouter dans la configuration FamilyPlanner.
 */
@Composable
private fun WaitingInvitationContent(
    email: String,
    onRetry: () -> Unit,
    onSignOut: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "⏳",
            style = MaterialTheme.typography.displayMedium
        )

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "En attente d'invitation",
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.onBackground
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "Votre compte Google n'est pas encore associé à une famille FamilyPlanner.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Email en surbrillance
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = MaterialTheme.shapes.medium
        ) {
            Text(
                text = email,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.SemiBold
                ),
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "Communiquez cet email à l'administrateur de votre groupe pour être invité.",
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(32.dp))

        // Bouton réessayer (l'admin a peut-être ajouté l'utilisateur entre-temps)
        Button(
            onClick = onRetry,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Actualiser")
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Bouton se déconnecter / changer de compte
        OutlinedButton(
            onClick = onSignOut,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Se déconnecter / Changer de compte")
        }
    }
}

/**
 * Contenu état Error — Message d'erreur + bouton Réessayer.
 */
@Composable
private fun ErrorContent(
    message: String,
    onRetry: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "⚠️",
            style = MaterialTheme.typography.displayMedium
        )

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "Connexion échouée",
            style = MaterialTheme.typography.headlineSmall.copy(
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.error
        )

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(32.dp))

        Button(
            onClick = onRetry,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Réessayer")
        }
    }
}
