package com.familyplanner.data.repository

import android.accounts.Account
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.familyplanner.AppLog
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.familyplanner.data.google.TokenRefresher
import com.familyplanner.di.AccessTokenHolder
import com.familyplanner.di.WebClientId
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.ClearTokenRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

const val SCOPE_CALENDAR = "https://www.googleapis.com/auth/calendar"

/** Identité Google obtenue par Credential Manager. */
data class GoogleIdentity(val email: String, val displayName: String)

sealed class IdentityResult {
    data class Success(val identity: GoogleIdentity) : IdentityResult()
    /** Aucun compte déjà autorisé (connexion silencieuse) ou annulation par l'utilisateur. */
    object NotSignedIn : IdentityResult()
    data class Error(val message: String) : IdentityResult()
}

sealed class AuthorizeResult {
    object Granted : AuthorizeResult()
    data class NeedsConsent(val pendingIntent: PendingIntent) : AuthorizeResult()
    data class Error(val message: String) : AuthorizeResult()
}

/**
 * Authentification (§7) : l'identité (Credential Manager) et l'autorisation d'accès à l'API
 * Calendar (`AuthorizationClient`) sont deux étapes séparées. L'`idToken` ne sert pas à appeler
 * l'API.
 *
 * Singleton porté par l'`ApplicationContext` : le renouvellement du token sur 401 ne dépend
 * d'aucun écran (B09).
 */
@Singleton
class AuthService @Inject constructor(
    @ApplicationContext private val appContext: Context,
    private val tokenHolder: AccessTokenHolder,
    @WebClientId private val webClientId: String
) : TokenRefresher {

    @Volatile
    var currentIdentity: GoogleIdentity? = null
        private set

    private val refreshMutex = Mutex()
    @Volatile
    private var lastRefreshAt = 0L

    /**
     * Connexion par Credential Manager. Silencieuse : uniquement un compte déjà autorisé, choisi
     * automatiquement. Credential Manager exige un contexte d'Activity.
     */
    suspend fun signIn(activityContext: Context, silent: Boolean): IdentityResult {
        val option = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(silent)
            .setAutoSelectEnabled(silent)
            .setServerClientId(webClientId)
            .build()
        val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
        return try {
            val credential = CredentialManager.create(activityContext).getCredential(activityContext, request).credential
            if (credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                return IdentityResult.Error("Type d'identifiant inattendu : ${credential.type}")
            }
            val google = GoogleIdTokenCredential.createFrom(credential.data)
            val email = google.email?.lowercase()
                ?: return IdentityResult.Error("Google n'a pas fourni d'adresse e-mail.")
            val identity = GoogleIdentity(email, google.givenName ?: google.displayName ?: email.substringBefore('@'))
            currentIdentity = identity
            IdentityResult.Success(identity)
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialCancellationException) {
            IdentityResult.NotSignedIn
        } catch (e: NoCredentialException) {
            if (silent) IdentityResult.NotSignedIn
            else IdentityResult.Error("Aucun compte Google sur cet appareil. Ajoutez-en un dans les paramètres.")
        } catch (e: GetCredentialException) {
            AppLog.w(TAG, "signIn", e)
            if (silent) IdentityResult.NotSignedIn else IdentityResult.Error("Connexion à Google impossible. Vérifiez le réseau et réessayez.")
        }
    }

    /**
     * Demande l'accès à l'API Calendar pour le compte connecté. Silencieux si le consentement a
     * déjà été donné ; sinon renvoie le `PendingIntent` de consentement à lancer par l'écran.
     */
    suspend fun authorize(): AuthorizeResult {
        val identity = currentIdentity ?: return AuthorizeResult.Error("Aucun compte connecté.")
        val request = AuthorizationRequest.Builder()
            .setRequestedScopes(listOf(Scope(SCOPE_CALENDAR)))
            .setAccount(Account(identity.email, "com.google"))
            .build()
        return try {
            handle(Identity.getAuthorizationClient(appContext).authorize(request).await())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "authorize", e)
            AuthorizeResult.Error("Autorisation Google Agenda impossible. Vérifiez le réseau et réessayez.")
        }
    }

    /** Résultat de l'écran de consentement. */
    fun handleConsentResult(data: Intent?): AuthorizeResult = try {
        handle(Identity.getAuthorizationClient(appContext).getAuthorizationResultFromIntent(data))
    } catch (e: Exception) {
        AppLog.w(TAG, "handleConsentResult", e)
        AuthorizeResult.Error("Accès à Google Agenda refusé.")
    }

    private fun handle(result: AuthorizationResult): AuthorizeResult {
        if (result.hasResolution()) {
            val intent = result.pendingIntent ?: return AuthorizeResult.Error("Consentement requis mais indisponible.")
            return AuthorizeResult.NeedsConsent(intent)
        }
        val token = result.accessToken ?: return AuthorizeResult.Error("Google n'a pas fourni de jeton d'accès.")
        tokenHolder.update(token)
        return AuthorizeResult.Granted
    }

    /**
     * Renouvellement sur 401 (§7.2, étape 4) : on retire le token expiré du cache de Google Play
     * Services, puis on rappelle `authorize()` sans interface. Plusieurs 401 simultanés ne
     * déclenchent qu'un seul renouvellement.
     */
    override suspend fun refresh(): Boolean = refreshMutex.withLock {
        if (System.currentTimeMillis() - lastRefreshAt < REFRESH_DEBOUNCE_MS) return@withLock true
        tokenHolder.token?.let { clearCachedToken(it) }
        val ok = authorize() is AuthorizeResult.Granted
        if (ok) lastRefreshAt = System.currentTimeMillis()
        AppLog.d(TAG, "refresh : ${if (ok) "token renouvelé" else "échec, action de l'utilisateur requise"}")
        ok
    }

    /** Retire un token du cache de Google Play Services : il ne sera plus jamais renvoyé. */
    private suspend fun clearCachedToken(token: String) {
        try {
            Identity.getAuthorizationClient(appContext)
                .clearToken(ClearTokenRequest.builder().setToken(token).build()).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "clearToken (sans conséquence)", e)
        }
    }

    /**
     * Déconnexion (§7.2, étape 5). Le token est aussi retiré du cache de Google Play Services, pour
     * qu'aucune autre session ne le réutilise jusqu'à son expiration.
     */
    suspend fun signOut() {
        tokenHolder.token?.let { clearCachedToken(it) }
        tokenHolder.clear()
        currentIdentity = null
        try {
            CredentialManager.create(appContext).clearCredentialState(ClearCredentialStateRequest())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "clearCredentialState (sans conséquence)", e)
        }
    }

    private companion object {
        const val TAG = "AuthService"
        const val REFRESH_DEBOUNCE_MS = 5_000L
    }
}
