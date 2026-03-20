package com.familyplanner.di

import android.util.Log
import com.google.api.client.http.HttpRequest
import com.google.api.client.http.HttpRequestInitializer
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Implémentation de [HttpRequestInitializer] qui injecte dynamiquement
 * l'`Authorization: Bearer <access_token>` header dans chaque requête
 * sortante vers l'API Google Calendar.
 *
 * Utilise [AccessTokenHolder] pour lire le token courant au moment de l'appel
 * (lecture lazy, thread-safe via `@Volatile`).
 *
 * **Avantage vs rebuild du client Calendar :**
 * Le client Calendar est un Singleton instancié une seule fois par Hilt.
 * Plutôt que de recréer le client à chaque refresh de token, on lit le token
 * depuis le holder à la dernière seconde (avant l'envoi HTTP). Cela permet :
 * - Un seul client Calendar partagé (économie de mémoire + connexions).
 * - La transparence du refresh côté Repository (aucun couplage avec AuthViewModel).
 *
 * **Utilisation :**
 * ```kotlin
 * Calendar.Builder(transport, jsonFactory, bearerTokenInitializer)
 *     .setApplicationName("FamilyPlanner")
 *     .build()
 * ```
 *
 * @param tokenHolder  Singleton détenant le token OAuth2 courant.
 */
@Singleton
class BearerTokenInitializer @Inject constructor(
    private val tokenHolder: AccessTokenHolder
) : HttpRequestInitializer {

    /**
     * Appelé par le client Google API avant chaque requête HTTP.
     *
     * - Si un token est disponible : ajoute le header `Authorization: Bearer <token>`.
     * - Sinon : loggue un avertissement (la requête sera rejetée avec HTTP 401).
     */
    override fun initialize(request: HttpRequest) {
        val token = tokenHolder.token
        if (token != null) {
            request.headers["Authorization"] = "Bearer $token"
        } else {
            Log.w(
                "BearerTokenInitializer",
                "initialize: aucun access token disponible — requête Calendar non authentifiée"
            )
        }
    }
}
