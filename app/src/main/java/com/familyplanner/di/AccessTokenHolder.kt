package com.familyplanner.di

import javax.inject.Inject
import javax.inject.Singleton

/**
 * Access token OAuth2 courant, conservé en mémoire uniquement (§7.2). Écrit par
 * [com.familyplanner.data.repository.AuthService], lu par [BearerTokenInitializer].
 */
@Singleton
class AccessTokenHolder @Inject constructor() {

    @Volatile
    var token: String? = null
        private set

    fun update(newToken: String) {
        token = newToken
    }

    fun clear() {
        token = null
    }
}
