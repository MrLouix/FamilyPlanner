package com.familyplanner.desktop

import com.familyplanner.data.repository.GoogleIdentity
import java.io.IOException
import java.util.concurrent.CountDownLatch

/** [OAuthClient] en mémoire : compte mémorisé, jetons et réponses du navigateur simulés. */
class FakeOAuthClient(
    override var isConfigured: Boolean = true,
    var stored: GoogleIdentity? = null,
    var token: String? = "token-1"
) : OAuthClient {
    var networkDown = false
    /** Réponse du navigateur : identité, exception, ou blocage jusqu'à [cancelAuthorization]. */
    var browser: () -> GoogleIdentity = { GoogleIdentity("papa@gmail.com", "Papa") }
    var refreshCount = 0
    var cancelled = false
    private val cancelLatch = CountDownLatch(1)

    override fun storedIdentity(): GoogleIdentity? = stored

    override fun accessToken(forceRefresh: Boolean): String? {
        if (networkDown) throw IOException("réseau indisponible")
        if (forceRefresh) {
            refreshCount++
            token = token?.let { "token-${refreshCount + 1}" }
        }
        return token
    }

    override fun authorizeInBrowser(): GoogleIdentity = browser().also { stored = it }

    /** À utiliser comme [browser] : bloque jusqu'à l'annulation. */
    fun blockUntilCancelled(): GoogleIdentity {
        cancelLatch.await()
        throw AuthorizationCancelledException("annulée")
    }

    override fun cancelAuthorization() {
        cancelled = true
        cancelLatch.countDown()
    }

    override fun forget() {
        stored = null
        token = null
    }
}
