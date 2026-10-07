package com.familyplanner.di

import android.util.Log
import com.google.api.client.http.HttpRequest
import com.google.api.client.http.HttpRequestInitializer
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Ajoute `Authorization: Bearer <token>` à chaque requête du client Google, en lisant le token
 * courant dans [AccessTokenHolder] au moment de l'envoi.
 */
@Singleton
class BearerTokenInitializer @Inject constructor(
    private val tokenHolder: AccessTokenHolder
) : HttpRequestInitializer {

    override fun initialize(request: HttpRequest) {
        val token = tokenHolder.token
        if (token != null) {
            request.headers.authorization = "Bearer $token"
        } else {
            Log.w("BearerTokenInitializer", "aucun access token : requête non authentifiée")
        }
        // Les nouvelles tentatives sont gérées par ApiCallExecutor, pas par le client Google.
        request.numberOfRetries = 0
    }
}
