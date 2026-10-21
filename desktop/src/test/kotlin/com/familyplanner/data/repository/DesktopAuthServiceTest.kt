package com.familyplanner.data.repository

import com.familyplanner.desktop.AuthorizationCancelledException
import com.familyplanner.desktop.FakeOAuthClient
import com.familyplanner.di.AccessTokenHolder
import com.familyplanner.platform.UiContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class DesktopAuthServiceTest {

    private val papa = GoogleIdentity("papa@gmail.com", "Papa")
    private val tokens = AccessTokenHolder()
    private var now = 0L

    @Test
    fun `connexion silencieuse sans compte mémorisé`() = runTest {
        val auth = AuthService(tokens, FakeOAuthClient(stored = null), StandardTestDispatcher(testScheduler))
        assertEquals(IdentityResult.NotSignedIn, auth.signIn(UiContext, silent = true))
        assertNull(auth.currentIdentity)
    }

    @Test
    fun `connexion silencieuse hors ligne avec le compte mémorisé`() = runTest {
        val oauth = FakeOAuthClient(stored = papa).apply { networkDown = true }
        val auth = AuthService(tokens, oauth, StandardTestDispatcher(testScheduler))
        assertEquals(IdentityResult.Success(papa), auth.signIn(UiContext, silent = true))
        // Puis l'autorisation échoue sur le réseau : SessionManager passe en hors ligne.
        assertTrue(auth.authorize() is AuthorizeResult.Error)
        assertEquals(papa, auth.currentIdentity)
    }

    @Test
    fun `client OAuth absent du build`() = runTest {
        val auth = AuthService(tokens, FakeOAuthClient(isConfigured = false, stored = papa), StandardTestDispatcher(testScheduler))
        assertEquals(IdentityResult.NotSignedIn, auth.signIn(UiContext, silent = true))
        assertTrue(auth.signIn(UiContext, silent = false) is IdentityResult.Error)
    }

    @Test
    fun `connexion dans le navigateur puis autorisation`() = runTest {
        val auth = AuthService(tokens, FakeOAuthClient(), StandardTestDispatcher(testScheduler))
        assertEquals(IdentityResult.Success(papa), auth.signIn(UiContext, silent = false))
        assertEquals(AuthorizeResult.Granted, auth.authorize())
        assertEquals("token-1", tokens.token)
    }

    @Test
    fun `refus dans le navigateur ou réseau coupé`() = runTest {
        val oauth = FakeOAuthClient()
        val auth = AuthService(tokens, oauth, StandardTestDispatcher(testScheduler))
        oauth.browser = { throw AuthorizationCancelledException("access_denied") }
        assertEquals(IdentityResult.NotSignedIn, auth.signIn(UiContext, silent = false))
        oauth.browser = { throw IOException("réseau") }
        assertTrue(auth.signIn(UiContext, silent = false) is IdentityResult.Error)
        assertNull(auth.currentIdentity)
    }

    @Test
    fun `navigateur abandonné : connexion annulée après le délai`() = runBlocking {
        val oauth = FakeOAuthClient()
        oauth.browser = oauth::blockUntilCancelled
        val auth = AuthService(tokens, oauth, Dispatchers.IO, browserTimeoutMs = 200)
        assertEquals(IdentityResult.NotSignedIn, auth.signIn(UiContext, silent = false))
        assertTrue(oauth.cancelled)
    }

    @Test
    fun `autorisation retirée chez Google : compte oublié`() = runTest {
        val oauth = FakeOAuthClient(stored = papa, token = null)
        val auth = AuthService(tokens, oauth, StandardTestDispatcher(testScheduler))
        auth.signIn(UiContext, silent = true)
        assertTrue(auth.authorize() is AuthorizeResult.Error)
        assertNull(auth.currentIdentity)
    }

    @Test
    fun `plusieurs 401 rapprochés ne renouvellent le token qu'une fois`() = runTest {
        val oauth = FakeOAuthClient(stored = papa)
        val auth = AuthService(tokens, oauth, StandardTestDispatcher(testScheduler)) { now }
        now = 100_000L
        assertTrue(auth.refresh())
        assertTrue(auth.refresh())
        assertEquals(1, oauth.refreshCount)
        assertEquals("token-2", tokens.token)
        now += 10_000L
        assertTrue(auth.refresh())
        assertEquals(2, oauth.refreshCount)
    }

    @Test
    fun `échec du renouvellement`() = runTest {
        val oauth = FakeOAuthClient(stored = papa).apply { networkDown = true }
        val auth = AuthService(tokens, oauth, StandardTestDispatcher(testScheduler)) { 100_000L }
        assertEquals(false, auth.refresh())
    }

    @Test
    fun `déconnexion : jetons et compte oubliés`() = runTest {
        val oauth = FakeOAuthClient(stored = papa)
        val auth = AuthService(tokens, oauth, StandardTestDispatcher(testScheduler))
        auth.signIn(UiContext, silent = true)
        auth.authorize()
        auth.signOut()
        assertNull(tokens.token)
        assertNull(auth.currentIdentity)
        assertNull(oauth.storedIdentity())
    }
}
