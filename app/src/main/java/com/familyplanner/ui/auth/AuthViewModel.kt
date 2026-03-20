package com.familyplanner.ui.auth

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.familyplanner.data.cache.LocalCacheManager
import com.familyplanner.data.model.AppUser
import com.familyplanner.data.repository.AuthService
import com.familyplanner.data.repository.ConfigRepository
import com.familyplanner.data.repository.GetTokenResult
import com.familyplanner.data.repository.TokenRefreshCallback
import com.familyplanner.di.AccessTokenHolder
import com.familyplanner.di.DelegatingTokenRefreshCallback
import com.familyplanner.di.WebClientId
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import javax.inject.Inject

// ---------------------------------------------------------------------------
// AuthState — états du flux d'authentification
// ---------------------------------------------------------------------------

/**
 * États possibles de l'authentification FamilyPlanner.
 *
 * - [Idle]                  : État initial, aucune opération en cours.
 * - [Loading]               : Connexion ou déconnexion en cours.
 * - [NeedsCalendarPermission] : Consentement Calendar requis (intent à lancer).
 * - [Authenticated]         : Utilisateur connecté et reconnu dans la config.
 * - [WaitingInvitation]     : Utilisateur connecté mais pas dans USER_DEF.
 * - [Error]                 : Erreur survenue, message affiché.
 */
sealed class AuthState {
    /** Aucune opération en cours — bouton "Se connecter" visible. */
    object Idle : AuthState()

    /** Connexion / vérification / déconnexion en cours. */
    object Loading : AuthState()

    /**
     * Le scope Google Calendar n'a pas encore été accordé.
     * L'UI doit lancer [intent] pour afficher l'écran de consentement Google.
     *
     * Après retour de l'activité (résultat OK), appeler [AuthViewModel.onCalendarPermissionGranted].
     *
     * @param intent  Intent à lancer via `ActivityResultLauncher` ou `startActivityForResult`.
     * @param user    Utilisateur déjà identifié (idToken valide) en attente du token Calendar.
     * @param email   Email Google de l'utilisateur (pour relancer getCalendarAccessToken après).
     */
    data class NeedsCalendarPermission(
        val intent: Intent,
        val user: AppUser,
        val email: String
    ) : AuthState()

    /**
     * Connexion réussie et utilisateur reconnu dans FamilyPlanner_Config.
     *
     * @param user        Profil de l'utilisateur connecté.
     * @param accessToken Token OAuth2 pour les appels API Calendar.
     */
    data class Authenticated(val user: AppUser, val accessToken: String) : AuthState()

    /**
     * Utilisateur Google reconnu mais absent de USER_DEF dans FamilyPlanner_Config.
     *
     * @param email Email Google de l'utilisateur en attente.
     */
    data class WaitingInvitation(val email: String) : AuthState()

    /**
     * Une erreur est survenue.
     *
     * @param message  Message lisible pour l'utilisateur.
     * @param cause    Exception d'origine (optionnelle).
     */
    data class Error(val message: String, val cause: Throwable? = null) : AuthState()
}

// ---------------------------------------------------------------------------
// AuthViewModel
// ---------------------------------------------------------------------------

private const val TAG = "AuthViewModel"

/**
 * ViewModel d'authentification pour FamilyPlanner.
 *
 * ## Flux complet d'authentification
 *
 * 1. `signIn(context)` → Credential Manager (bottom sheet Google) → `idToken` + `email`
 * 2. [AuthService.getCalendarAccessToken] → `access_token` OAuth2 pour Calendar
 *    - Si scope pas encore accordé → [AuthState.NeedsCalendarPermission]
 *    - L'UI lance l'intent de consentement Google
 *    - Après consentement → [onCalendarPermissionGranted]
 * 3. [AccessTokenHolder.update] → token stocké, disponible pour [BearerTokenInitializer]
 * 4. Vérification dans FamilyPlanner_Config → [AuthState.Authenticated] ou [WaitingInvitation]
 *
 * ## Refresh silencieux (HTTP 401)
 *
 * - [GoogleCalendarRepositoryImpl] appelle [TokenRefreshCallback.refreshToken] sur 401
 * - [refreshToken] rappelle [AuthService.getCalendarAccessToken] silencieusement
 * - [AccessTokenHolder.update] met à jour le token → la prochaine requête Calendar passe
 *
 * ## Déconnexion
 *
 * - [signOut] efface le token dans [AccessTokenHolder], vide le cache, revient à [Idle]
 *
 * @param configRepository      Repository de configuration FamilyPlanner.
 * @param cacheManager          Gestionnaire de cache local.
 * @param webClientId           Web Client ID OAuth2.
 * @param delegatingCallback    Singleton holder du callback de refresh.
 * @param authService           Service d'obtention des tokens OAuth2 Calendar.
 * @param tokenHolder           Singleton détenant le token courant.
 */
@HiltViewModel
class AuthViewModel @Inject constructor(
    private val configRepository: ConfigRepository,
    private val cacheManager: LocalCacheManager,
    @WebClientId private val webClientId: String,
    private val delegatingCallback: DelegatingTokenRefreshCallback,
    private val authService: AuthService,
    private val tokenHolder: AccessTokenHolder
) : ViewModel(), TokenRefreshCallback {

    // -----------------------------------------------------------------------
    // État interne
    // -----------------------------------------------------------------------

    private val _authState = MutableStateFlow<AuthState>(AuthState.Idle)

    /** État d'authentification exposé à la Compose UI. */
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    /** Dernier context Android utilisé — nécessaire pour les refresh silencieux. */
    private var lastContext: Context? = null

    /** Email de l'utilisateur courant — nécessaire pour les refresh de token. */
    private var currentEmail: String? = null

    init {
        // Enregistre ce ViewModel comme délégué pour les refresh silencieux de token.
        delegatingCallback.setDelegate(this)
        Log.d(TAG, "init: delegate enregistré dans DelegatingTokenRefreshCallback")
    }

    // -----------------------------------------------------------------------
    // signIn
    // -----------------------------------------------------------------------

    /**
     * Lance le flux de connexion Google.
     *
     * Étapes :
     * 1. Credential Manager → idToken + email
     * 2. [AuthService.getCalendarAccessToken] → access_token OAuth2 Calendar
     * 3. Vérification USER_DEF → [AuthState.Authenticated] ou [WaitingInvitation]
     *
     * @param context  Activity context (requis par Credential Manager).
     */
    fun signIn(context: Context) {
        if (_authState.value is AuthState.Loading) return
        lastContext = context
        _authState.value = AuthState.Loading

        viewModelScope.launch {
            try {
                val result = requestCredential(context, filterByAuthorizedAccounts = false)
                handleCredentialResult(context, result)
            } catch (e: GetCredentialCancellationException) {
                Log.d(TAG, "signIn: annulé par l'utilisateur")
                _authState.value = AuthState.Idle
            } catch (e: NoCredentialException) {
                Log.d(TAG, "signIn: aucun compte disponible")
                _authState.value = AuthState.Error(
                    message = "Aucun compte Google disponible sur cet appareil.",
                    cause   = e
                )
            } catch (e: GetCredentialException) {
                Log.e(TAG, "signIn: GetCredentialException", e)
                _authState.value = AuthState.Error(
                    message = "Connexion impossible : ${e.message}",
                    cause   = e
                )
            } catch (e: Exception) {
                Log.e(TAG, "signIn: erreur inattendue", e)
                _authState.value = AuthState.Error(
                    message = "Erreur inattendue : ${e.message}",
                    cause   = e
                )
            }
        }
    }

    // -----------------------------------------------------------------------
    // onCalendarPermissionGranted
    // -----------------------------------------------------------------------

    /**
     * Appelé après que l'utilisateur a accordé le scope Calendar via l'intent de consentement.
     *
     * Relance l'obtention du token Calendar et finalise l'authentification.
     *
     * @param context  Activity context.
     */
    fun onCalendarPermissionGranted(context: Context) {
        val currentState = _authState.value
        if (currentState !is AuthState.NeedsCalendarPermission) {
            Log.w(TAG, "onCalendarPermissionGranted: état inattendu $currentState")
            return
        }

        lastContext = context
        _authState.value = AuthState.Loading

        viewModelScope.launch {
            obtainCalendarTokenAndFinalize(context, currentState.email, currentState.user)
        }
    }

    // -----------------------------------------------------------------------
    // signOut
    // -----------------------------------------------------------------------

    /**
     * Déconnecte l'utilisateur et nettoie tous les états.
     */
    fun signOut() {
        viewModelScope.launch {
            _authState.value = AuthState.Loading

            try {
                val ctx = lastContext
                if (ctx != null) {
                    val credentialManager = CredentialManager.create(ctx)
                    credentialManager.clearCredentialState(ClearCredentialStateRequest())
                    Log.d(TAG, "signOut: credential state effacé")
                }

                // Effacer le token Calendar
                tokenHolder.clear()
                currentEmail = null
                cacheManager.clearAll()
                delegatingCallback.clearDelegate()

                _authState.value = AuthState.Idle
                Log.d(TAG, "signOut: déconnexion terminée")

            } catch (e: Exception) {
                Log.w(TAG, "signOut: erreur lors de la déconnexion (non critique)", e)
                tokenHolder.clear()
                currentEmail = null
                _authState.value = AuthState.Idle
            }
        }
    }

    // -----------------------------------------------------------------------
    // refreshToken (TokenRefreshCallback)
    // -----------------------------------------------------------------------

    /**
     * Refresh silencieux du token OAuth2 Calendar.
     *
     * Appelé par [GoogleCalendarRepositoryImpl] sur HTTP 401.
     * Invalide le token expiré puis en obtient un nouveau via AccountManager.
     *
     * @return Le nouveau access_token si le refresh réussit, null sinon.
     */
    override suspend fun refreshToken(): String? {
        val ctx   = lastContext ?: run {
            Log.w(TAG, "refreshToken: contexte null, impossible de rafraîchir")
            return null
        }
        val email = currentEmail ?: run {
            Log.w(TAG, "refreshToken: email null, impossible de rafraîchir")
            return null
        }

        return try {
            Log.d(TAG, "refreshToken: tentative de refresh silencieux pour $email")

            // Invalider le token expiré pour forcer AccountManager à en obtenir un nouveau
            val expiredToken = tokenHolder.token
            if (expiredToken != null) {
                authService.invalidateToken(ctx, email, expiredToken)
            }

            // Obtenir un nouveau token
            when (val result = authService.getCalendarAccessToken(ctx, email)) {
                is GetTokenResult.Success -> {
                    tokenHolder.update(result.accessToken)
                    Log.d(TAG, "refreshToken: token rafraîchi avec succès")
                    result.accessToken
                }
                is GetTokenResult.NeedsPermission -> {
                    // Le refresh silencieux échoue → scope révoqué ? Demander reconnexion.
                    Log.w(TAG, "refreshToken: scope révoqué, reconnexion manuelle requise")
                    null
                }
                is GetTokenResult.Error -> {
                    Log.e(TAG, "refreshToken: échec — ${result.message}", result.cause)
                    null
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "refreshToken: erreur inattendue", e)
            null
        }
    }

    // -----------------------------------------------------------------------
    // Helpers privés
    // -----------------------------------------------------------------------

    /**
     * Construit et exécute la requête Credential Manager.
     */
    private suspend fun requestCredential(
        context: Context,
        filterByAuthorizedAccounts: Boolean
    ): androidx.credentials.GetCredentialResponse {
        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(filterByAuthorizedAccounts)
            .setServerClientId(webClientId)
            .setAutoSelectEnabled(filterByAuthorizedAccounts)
            .build()

        val request = GetCredentialRequest.Builder()
            .addCredentialOption(googleIdOption)
            .build()

        return CredentialManager.create(context).getCredential(context, request)
    }

    /**
     * Traite le résultat Credential Manager :
     * 1. Extrait email + idToken
     * 2. Obtient l'access_token Calendar via [AuthService]
     * 3. Vérifie USER_DEF et émet l'état final
     */
    private suspend fun handleCredentialResult(
        context: Context,
        result: androidx.credentials.GetCredentialResponse
    ) {
        val credential = result.credential

        if (credential.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
            Log.e(TAG, "handleCredentialResult: type inattendu : ${credential.type}")
            _authState.value = AuthState.Error("Type de credential Google inattendu.")
            return
        }

        val googleIdCredential = GoogleIdTokenCredential.createFrom(credential.data)
        val email = googleIdCredential.id
        Log.d(TAG, "handleCredentialResult: idToken reçu pour $email")

        currentEmail = email

        // Résoudre l'AppUser depuis la config
        val appUser = resolveAppUser(googleIdCredential) ?: return // État mis à jour dans resolveAppUser

        // Obtenir l'access_token OAuth2 Calendar (différent de l'idToken !)
        obtainCalendarTokenAndFinalize(context, email, appUser)
    }

    /**
     * Obtient l'access_token Calendar et finalise l'authentification.
     *
     * Si le scope n'est pas encore accordé → [AuthState.NeedsCalendarPermission].
     * Si succès → [AuthState.Authenticated] avec le vrai access_token OAuth2.
     */
    private suspend fun obtainCalendarTokenAndFinalize(
        context: Context,
        email: String,
        appUser: AppUser
    ) {
        when (val tokenResult = authService.getCalendarAccessToken(context, email)) {
            is GetTokenResult.Success -> {
                // Stocker le token pour BearerTokenInitializer
                tokenHolder.update(tokenResult.accessToken)
                Log.d(TAG, "obtainCalendarTokenAndFinalize: access_token Calendar obtenu pour $email")
                _authState.value = AuthState.Authenticated(
                    user        = appUser,
                    accessToken = tokenResult.accessToken
                )
            }

            is GetTokenResult.NeedsPermission -> {
                // L'utilisateur doit consentir au scope Calendar
                Log.i(TAG, "obtainCalendarTokenAndFinalize: consentement Calendar requis pour $email")
                _authState.value = AuthState.NeedsCalendarPermission(
                    intent = tokenResult.intent,
                    user   = appUser,
                    email  = email
                )
            }

            is GetTokenResult.Error -> {
                Log.e(TAG, "obtainCalendarTokenAndFinalize: erreur — ${tokenResult.message}", tokenResult.cause)
                _authState.value = AuthState.Error(
                    message = "Impossible d'obtenir les droits Google Calendar : ${tokenResult.message}",
                    cause   = tokenResult.cause
                )
            }
        }
    }

    /**
     * Résout l'[AppUser] depuis la configuration FamilyPlanner.
     *
     * - Premier lancement → admin par défaut
     * - Email dans USER_DEF → AppUser correspondant
     * - Email absent → [AuthState.WaitingInvitation] (retourne null)
     *
     * Met à jour [_authState] en cas d'erreur ou WaitingInvitation.
     *
     * @return L'[AppUser] trouvé, ou null si l'état a été mis à jour (WaitingInvitation/Error).
     */
    private suspend fun resolveAppUser(googleIdCredential: GoogleIdTokenCredential): AppUser? {
        val email = googleIdCredential.id

        return try {
            if (configRepository.isFirstLaunch()) {
                Log.d(TAG, "resolveAppUser: premier lancement détecté pour $email")
                AppUser(
                    userId      = java.util.UUID.randomUUID().toString(),
                    displayName = googleIdCredential.displayName ?: email.substringBefore("@"),
                    googleEmail = email,
                    isAdmin     = true
                )
            } else {
                val config  = configRepository.loadConfig()
                val appUser = config.users.firstOrNull {
                    it.googleEmail.equals(email, ignoreCase = true)
                }

                if (appUser != null) {
                    Log.d(TAG, "resolveAppUser: ${appUser.displayName} trouvé dans USER_DEF")
                    appUser
                } else {
                    Log.d(TAG, "resolveAppUser: $email absent de USER_DEF → WaitingInvitation")
                    _authState.value = AuthState.WaitingInvitation(email = email)
                    null
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "resolveAppUser: erreur lors du chargement de la config", e)
            _authState.value = AuthState.Error(
                message = "Connexion réussie mais impossible de charger la configuration : ${e.message}",
                cause   = e
            )
            null
        }
    }
}
