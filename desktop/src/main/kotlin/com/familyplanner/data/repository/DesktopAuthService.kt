package com.familyplanner.data.repository

import com.familyplanner.AppLog
import com.familyplanner.data.google.TokenRefresher
import com.familyplanner.desktop.AuthorizationCancelledException
import com.familyplanner.desktop.OAuthClient
import com.familyplanner.di.AccessTokenHolder
import com.familyplanner.platform.ConsentResponse
import com.familyplanner.platform.UiContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException

/**
 * Authentification sur le bureau (§7), même interface que la version Android utilisée par
 * [com.familyplanner.data.session.SessionManager] : identité et accès à Google Agenda sont obtenus
 * ensemble dans le navigateur ([OAuthClient]).
 */
class AuthService(
    private val tokenHolder: AccessTokenHolder,
    private val oauth: OAuthClient,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val browserTimeoutMs: Long = BROWSER_TIMEOUT_MS,
    private val clock: () -> Long = System::currentTimeMillis
) : TokenRefresher {

    @Volatile
    var currentIdentity: GoogleIdentity? = null
        private set

    private val refreshMutex = Mutex()
    @Volatile
    private var lastRefreshAt = 0L

    /**
     * Silencieuse : compte mémorisé, sans réseau (comme Credential Manager), ce qui permet
     * l'affichage hors ligne. Sinon : connexion dans le navigateur.
     */
    suspend fun signIn(activityContext: UiContext, silent: Boolean): IdentityResult {
        if (!oauth.isConfigured) {
            return if (silent) IdentityResult.NotSignedIn
            else IdentityResult.Error("Client OAuth de bureau absent de ce build : voir le README, « Application de bureau ».")
        }
        if (silent) {
            val identity = withContext(io) { oauth.storedIdentity() } ?: return IdentityResult.NotSignedIn
            currentIdentity = identity
            return IdentityResult.Success(identity)
        }
        return try {
            val identity = browserSignIn() ?: return IdentityResult.NotSignedIn
            currentIdentity = identity
            IdentityResult.Success(identity)
        } catch (e: CancellationException) {
            throw e
        } catch (e: AuthorizationCancelledException) {
            IdentityResult.NotSignedIn
        } catch (e: Exception) {
            AppLog.w(TAG, "signIn", e)
            IdentityResult.Error("Connexion à Google impossible. Vérifiez le réseau et réessayez.")
        }
    }

    /** Connexion dans le navigateur, abandonnée après [browserTimeoutMs] (fenêtre fermée…). */
    private suspend fun browserSignIn(): GoogleIdentity? = coroutineScope {
        val pending = async(io) { oauth.authorizeInBrowser() }
        val identity = withTimeoutOrNull(browserTimeoutMs) { pending.await() }
        if (identity == null) {
            oauth.cancelAuthorization()
            pending.cancel()
        }
        identity
    }

    /** Access token pour l'API Calendar, renouvelé sans interface. */
    suspend fun authorize(): AuthorizeResult {
        if (currentIdentity == null) return AuthorizeResult.Error("Aucun compte connecté.")
        return try {
            val token = withContext(io) { oauth.accessToken(forceRefresh = false) }
            if (token == null) {
                // Autorisation retirée chez Google : le compte mémorisé est oublié.
                currentIdentity = null
                return AuthorizeResult.Error(SESSION_EXPIRED)
            }
            tokenHolder.update(token)
            AuthorizeResult.Granted
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            AppLog.w(TAG, "authorize", e)
            AuthorizeResult.Error("Autorisation Google Agenda impossible. Vérifiez le réseau et réessayez.")
        }
    }

    /** Jamais appelé sur le bureau : le consentement est donné pendant la connexion. */
    fun handleConsentResult(data: ConsentResponse?): AuthorizeResult = AuthorizeResult.Error("Accès à Google Agenda refusé.")

    /** Renouvellement sur 401 (§7.2, étape 4) : un seul pour plusieurs 401 simultanés. */
    override suspend fun refresh(): Boolean = refreshMutex.withLock {
        if (clock() - lastRefreshAt < REFRESH_DEBOUNCE_MS) return@withLock true
        val token = try {
            withContext(io) { oauth.accessToken(forceRefresh = true) }
        } catch (e: IOException) {
            AppLog.w(TAG, "refresh", e)
            null
        }
        if (token != null) {
            tokenHolder.update(token)
            lastRefreshAt = clock()
        }
        AppLog.d(TAG, "refresh : ${if (token != null) "token renouvelé" else "échec, action de l'utilisateur requise"}")
        token != null
    }

    /** Déconnexion (§7.2, étape 5) : jetons et compte mémorisé effacés du poste. */
    suspend fun signOut() {
        tokenHolder.clear()
        currentIdentity = null
        withContext(io) { oauth.forget() }
    }

    private companion object {
        const val TAG = "AuthService"
        const val REFRESH_DEBOUNCE_MS = 5_000L
        const val BROWSER_TIMEOUT_MS = 5 * 60_000L
        const val SESSION_EXPIRED = "Autorisation Google expirée ou retirée : reconnectez-vous."
    }
}
