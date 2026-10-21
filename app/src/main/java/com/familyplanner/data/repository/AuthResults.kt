package com.familyplanner.data.repository

import com.familyplanner.platform.ConsentRequest

const val SCOPE_CALENDAR = "https://www.googleapis.com/auth/calendar"

/** Identité Google du compte connecté. */
data class GoogleIdentity(val email: String, val displayName: String)

sealed class IdentityResult {
    data class Success(val identity: GoogleIdentity) : IdentityResult()
    /** Aucun compte déjà autorisé (connexion silencieuse) ou annulation par l'utilisateur. */
    object NotSignedIn : IdentityResult()
    data class Error(val message: String) : IdentityResult()
}

sealed class AuthorizeResult {
    object Granted : AuthorizeResult()
    data class NeedsConsent(val pendingIntent: ConsentRequest) : AuthorizeResult()
    data class Error(val message: String) : AuthorizeResult()
}
