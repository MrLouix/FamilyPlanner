package com.familyplanner.data.repository

import android.accounts.Account
import android.content.Context
import android.util.Log
import com.google.android.gms.auth.GoogleAuthException
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.api.client.googleapis.extensions.android.gms.auth.GoogleAccountCredential
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "AuthService"

/**
 * Scope OAuth2 requis pour lire/écrire les agendas Google Calendar.
 *
 * Ce scope doit être demandé lors de l'authentification. Il donne accès à :
 * - Lister les agendas de l'utilisateur
 * - Créer / lire / modifier / supprimer des événements
 * - Gérer les partages (ACL)
 */
const val SCOPE_CALENDAR = "https://www.googleapis.com/auth/calendar"

/**
 * Service d'authentification OAuth2 pour FamilyPlanner.
 *
 * Responsable d'obtenir un **vrai access_token OAuth2** pour l'API Google Calendar,
 * distinct de l'`idToken` JWT retourné par le Credential Manager.
 *
 * ## Contexte
 *
 * Le Credential Manager Android (`GetGoogleIdOption`) retourne :
 * - un `idToken` (JWT) → identifie l'utilisateur, **ne peut pas** appeler Calendar
 * - **pas** d'access_token OAuth2 pour les APIs Google
 *
 * Pour appeler l'API Calendar, il faut un access_token avec le scope
 * `https://www.googleapis.com/auth/calendar`. Ce service utilise
 * **[GoogleAccountCredential]** + **[GoogleAuthUtil]** pour l'obtenir via AccountManager.
 *
 * ## Flux d'obtention du token
 *
 * 1. Après sign-in via Credential Manager (email obtenu)
 * 2. `getCalendarAccessToken(context, email)` est appelé
 * 3. [GoogleAuthUtil.getToken] interroge AccountManager sur l'appareil :
 *    - Si l'utilisateur a déjà accordé le scope → retourne le token silencieusement
 *    - Si ce n'est pas encore accordé → lance [UserRecoverableAuthException]
 *      (l'UI doit démarrer l'intent de permission)
 * 4. L'access_token est stocké dans [com.familyplanner.di.AccessTokenHolder]
 * 5. Le [com.familyplanner.di.BearerTokenInitializer] l'injecte automatiquement dans les requêtes Calendar
 *
 * ## Gestion de `UserRecoverableAuthException`
 *
 * Lorsque le scope Calendar n'a pas encore été accordé, [GoogleAuthUtil.getToken] lance
 * une [UserRecoverableAuthException]. L'appelant (AuthViewModel) doit alors :
 * - Exposer `AuthState.NeedsCalendarPermission(intent)` à l'UI
 * - Démarrer l'intent via `ActivityResultLauncher` pour afficher le consentement Google
 * - Après retour de l'activité, rappeler `getCalendarAccessToken()`
 *
 * @see com.familyplanner.di.AccessTokenHolder pour le stockage du token
 * @see com.familyplanner.di.BearerTokenInitializer pour l'injection dans Calendar
 * @see com.familyplanner.ui.auth.AuthViewModel pour l'orchestration
 */
@Singleton
class AuthService @Inject constructor() {

    // -----------------------------------------------------------------------
    // getCalendarAccessToken
    // -----------------------------------------------------------------------

    /**
     * Obtient un access_token OAuth2 valide pour l'API Google Calendar.
     *
     * Utilise [GoogleAuthUtil.getToken] sur un thread IO (appel bloquant).
     *
     * @param context  Contexte Android (Application ou Activity).
     * @param email    Email Google de l'utilisateur connecté.
     * @return Le résultat de l'obtention du token.
     */
    suspend fun getCalendarAccessToken(
        context: Context,
        email: String
    ): GetTokenResult = withContext(Dispatchers.IO) {
        val scope = "oauth2:$SCOPE_CALENDAR"
        val account = Account(email, "com.google")

        try {
            Log.d(TAG, "getCalendarAccessToken: demande token pour $email")
            val token = GoogleAuthUtil.getToken(context, account, scope)
            Log.d(TAG, "getCalendarAccessToken: token obtenu (${token.take(8)}…)")
            GetTokenResult.Success(token)
        } catch (e: UserRecoverableAuthException) {
            // Le scope n'a pas encore été accordé → l'utilisateur doit consentir
            Log.i(TAG, "getCalendarAccessToken: consentement requis pour $email → $e")
            val recoveryIntent = e.intent
            if (recoveryIntent != null) {
                GetTokenResult.NeedsPermission(recoveryIntent)
            } else {
                GetTokenResult.Error("Consentement requis mais aucun Intent fourni", e)
            }
        } catch (e: GoogleAuthException) {
            // Erreur permanente (compte supprimé, token révoqué, etc.)
            Log.e(TAG, "getCalendarAccessToken: GoogleAuthException pour $email", e)
            GetTokenResult.Error(e.message ?: "Erreur d'authentification Google", e)
        } catch (e: Exception) {
            Log.e(TAG, "getCalendarAccessToken: erreur inattendue pour $email", e)
            GetTokenResult.Error(e.message ?: "Erreur inattendue", e)
        }
    }

    // -----------------------------------------------------------------------
    // invalidateToken
    // -----------------------------------------------------------------------

    /**
     * Invalide le token OAuth2 côté AccountManager.
     *
     * À appeler sur HTTP 401 avant de tenter un refresh, pour forcer
     * [GoogleAuthUtil.getToken] à obtenir un nouveau token au prochain appel.
     *
     * @param context  Contexte Android.
     * @param email    Email Google de l'utilisateur.
     * @param token    Token expiré à invalider.
     */
    suspend fun invalidateToken(context: Context, email: String, token: String) =
        withContext(Dispatchers.IO) {
            try {
                GoogleAuthUtil.invalidateToken(context, token)
                Log.d(TAG, "invalidateToken: token invalidé pour $email")
            } catch (e: Exception) {
                Log.w(TAG, "invalidateToken: impossible d'invalider (non critique)", e)
            }
        }

    // -----------------------------------------------------------------------
    // buildGoogleAccountCredential
    // -----------------------------------------------------------------------

    /**
     * Construit un [GoogleAccountCredential] configuré avec le scope Calendar.
     *
     * Peut être utilisé comme [com.google.api.client.http.HttpRequestInitializer]
     * alternatif si on veut laisser la bibliothèque gérer les tokens automatiquement.
     *
     * Dans FamilyPlanner, on préfère [com.familyplanner.di.BearerTokenInitializer]
     * (token géré manuellement via [com.familyplanner.di.AccessTokenHolder]) pour
     * garder le contrôle sur les refresh et la gestion des erreurs 401.
     *
     * @param context  Application context.
     * @param email    Email Google du compte sélectionné.
     */
    fun buildGoogleAccountCredential(
        context: Context,
        email: String
    ): GoogleAccountCredential {
        return GoogleAccountCredential.usingOAuth2(
            context,
            listOf(SCOPE_CALENDAR)
        ).apply {
            selectedAccountName = email
        }
    }
}

// ---------------------------------------------------------------------------
// GetTokenResult — résultat scellé de getCalendarAccessToken
// ---------------------------------------------------------------------------

/**
 * Résultat possible de [AuthService.getCalendarAccessToken].
 *
 * - [Success]         : token obtenu, prêt pour les appels Calendar.
 * - [NeedsPermission] : l'utilisateur doit accorder le scope Calendar (UI required).
 * - [Error]           : erreur non récupérable.
 */
sealed class GetTokenResult {
    /** Token OAuth2 obtenu avec succès. */
    data class Success(val accessToken: String) : GetTokenResult()

    /**
     * Le scope Calendar n'a pas encore été accordé.
     * Lancer [intent] depuis une Activity pour afficher le consentement Google.
     */
    data class NeedsPermission(val intent: android.content.Intent) : GetTokenResult()

    /** Erreur lors de l'obtention du token. */
    data class Error(val message: String, val cause: Throwable? = null) : GetTokenResult()
}
