package com.familyplanner.desktop

import com.familyplanner.data.repository.GoogleIdentity
import java.io.IOException

/**
 * Connexion Google du poste (appels bloquants, à faire hors du thread principal). Séparée de
 * [com.familyplanner.data.repository.AuthService] pour en tester la logique sans Google.
 */
interface OAuthClient {
    /** `false` si le client OAuth n'est pas renseigné dans le build (voir README). */
    val isConfigured: Boolean

    /** Compte mémorisé lors de la dernière connexion, `null` s'il n'y en a pas. */
    fun storedIdentity(): GoogleIdentity?

    /**
     * Access token du compte mémorisé, renouvelé s'il expire (ou si [forceRefresh]). `null` si
     * aucun compte n'est mémorisé ou si Google a révoqué l'autorisation.
     *
     * @throws IOException réseau indisponible.
     */
    fun accessToken(forceRefresh: Boolean): String?

    /**
     * Connexion dans le navigateur (choix du compte et consentement), puis mémorisation du compte.
     *
     * @throws AuthorizationCancelledException refus, annulation ou [cancelAuthorization].
     * @throws IOException réseau indisponible.
     */
    fun authorizeInBrowser(): GoogleIdentity

    /** Interrompt [authorizeInBrowser] en cours (délai dépassé). */
    fun cancelAuthorization()

    /** Oublie le compte mémorisé et ses jetons. */
    fun forget()
}

class AuthorizationCancelledException(message: String) : IOException(message)
