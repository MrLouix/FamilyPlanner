package com.familyplanner.di

import android.util.Log
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Singleton détenant le token OAuth2 courant pour les appels à l'API Google Calendar.
 *
 * Mis à jour par [com.familyplanner.ui.auth.AuthViewModel] après chaque connexion
 * ou refresh réussi. Effacé à la déconnexion.
 *
 * Utilisé par [BearerTokenInitializer] pour injecter l'`Authorization: Bearer` header
 * dans chaque requête HTTP Calendar — sans avoir à recréer le client Calendar.
 *
 * Thread-safety : le champ `token` est `@Volatile` (lecture/écriture atomique).
 */
@Singleton
class AccessTokenHolder @Inject constructor() {

    @Volatile
    var token: String? = null
        private set

    /**
     * Met à jour le token stocké.
     *
     * @param newToken Nouveau access_token OAuth2 valide.
     */
    fun update(newToken: String) {
        token = newToken
        Log.d("AccessTokenHolder", "Access token OAuth2 mis à jour (${newToken.take(8)}…)")
    }

    /**
     * Efface le token (déconnexion ou invalidation).
     */
    fun clear() {
        token = null
        Log.d("AccessTokenHolder", "Access token effacé")
    }
}
