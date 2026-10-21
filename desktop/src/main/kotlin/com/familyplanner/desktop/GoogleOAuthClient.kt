package com.familyplanner.desktop

import com.familyplanner.AppLog
import com.familyplanner.data.repository.GoogleIdentity
import com.familyplanner.data.repository.SCOPE_CALENDAR
import com.google.api.client.auth.oauth2.AuthorizationCodeFlow
import com.google.api.client.auth.oauth2.Credential
import com.google.api.client.auth.oauth2.TokenResponseException
import com.google.api.client.extensions.java6.auth.oauth2.AuthorizationCodeInstalledApp
import com.google.api.client.extensions.jetty.auth.oauth2.LocalServerReceiver
import com.google.api.client.googleapis.auth.oauth2.GoogleAuthorizationCodeFlow
import com.google.api.client.http.GenericUrl
import com.google.api.client.http.HttpTransport
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.json.GenericJson
import com.google.api.client.json.JsonObjectParser
import com.google.api.client.json.gson.GsonFactory
import com.google.api.client.util.store.FileDataStoreFactory
import java.io.File
import java.util.Properties

/**
 * Connexion OAuth 2.0 « application de bureau » de Google : le navigateur du poste s'ouvre, Google
 * renvoie le code sur un port local (127.0.0.1), échangé avec PKCE contre les jetons.
 *
 * Le jeton de rafraîchissement est conservé dans [dataDir] (dossier de l'utilisateur), pour la
 * connexion silencieuse au démarrage. Le « secret » d'un client de bureau n'en est pas un pour
 * Google : il est distribué avec l'application.
 */
class GoogleOAuthClient(
    private val clientId: String,
    private val clientSecret: String,
    private val dataDir: File,
    private val transport: HttpTransport = NetHttpTransport()
) : OAuthClient {

    private val jsonFactory = GsonFactory.getDefaultInstance()
    private val identityFile get() = File(dataDir, "account.properties")

    private val flow: AuthorizationCodeFlow by lazy {
        GoogleAuthorizationCodeFlow.Builder(transport, jsonFactory, clientId, clientSecret, SCOPES)
            .setDataStoreFactory(FileDataStoreFactory(File(dataDir, "oauth")))
            .setAccessType("offline")
            .enablePKCE()
            .build()
    }

    @Volatile
    private var activeReceiver: LocalServerReceiver? = null

    override val isConfigured: Boolean get() = clientId.isNotBlank() && clientSecret.isNotBlank()

    override fun storedIdentity(): GoogleIdentity? {
        if (!isConfigured || flow.loadCredential(USER) == null) return null
        return readIdentity()
    }

    override fun accessToken(forceRefresh: Boolean): String? {
        if (!isConfigured) return null
        val credential = flow.loadCredential(USER) ?: return null
        if (!forceRefresh && credential.accessToken != null && (credential.expiresInSeconds ?: 0L) > MIN_VALIDITY_S) {
            return credential.accessToken
        }
        return try {
            if (credential.refreshToken()) credential.accessToken
            else {
                forget()
                null
            }
        } catch (e: TokenResponseException) {
            // invalid_grant : autorisation révoquée ou expirée, il faut se reconnecter.
            AppLog.w(TAG, "renouvellement refusé par Google", e)
            forget()
            null
        }
    }

    override fun authorizeInBrowser(): GoogleIdentity {
        check(isConfigured) { "Client OAuth de bureau non configuré" }
        val receiver = LocalServerReceiver.Builder().setHost("127.0.0.1").build()
        activeReceiver = receiver
        try {
            val redirectUri = receiver.redirectUri
            val url = flow.newAuthorizationUrl()
                .setRedirectUri(redirectUri)
                // Choix du compte à chaque connexion ; consentement redemandé pour que Google
                // renvoie un jeton de rafraîchissement, même après une déconnexion.
                .set("prompt", "select_account consent")
                .build()
            AuthorizationCodeInstalledApp.browse(url)
            val code = receiver.waitForCode()
                ?: throw AuthorizationCancelledException("connexion annulée")
            val tokens = flow.newTokenRequest(code).setRedirectUri(redirectUri).execute()
            val credential = flow.createAndStoreCredential(tokens, USER)
            val identity = fetchIdentity(credential)
            writeIdentity(identity)
            return identity
        } catch (e: AuthorizationCancelledException) {
            throw e
        } catch (e: java.io.IOException) {
            // LocalServerReceiver signale un refus (« access_denied ») par une IOException.
            if (e.message?.contains("User authorization failed") == true) throw AuthorizationCancelledException(e.message.orEmpty())
            throw e
        } finally {
            activeReceiver = null
            receiver.stop()
        }
    }

    override fun cancelAuthorization() {
        activeReceiver?.stop()
    }

    override fun forget() {
        try {
            flow.credentialDataStore.delete(USER)
        } catch (e: Exception) {
            AppLog.w(TAG, "suppression des jetons", e)
        }
        identityFile.delete()
    }

    /** Adresse et prénom du compte (point d'accès OpenID Connect `userinfo`). */
    private fun fetchIdentity(credential: Credential): GoogleIdentity {
        val request = transport.createRequestFactory(credential).buildGetRequest(GenericUrl(USERINFO_URL))
        request.parser = JsonObjectParser(jsonFactory)
        val info = request.execute().parseAs(GenericJson::class.java)
        val email = (info["email"] as? String)?.lowercase()
            ?: throw java.io.IOException("Google n'a pas fourni d'adresse e-mail.")
        val name = (info["given_name"] as? String) ?: (info["name"] as? String) ?: email.substringBefore('@')
        return GoogleIdentity(email, name)
    }

    private fun readIdentity(): GoogleIdentity? = try {
        if (!identityFile.exists()) null
        else {
            val props = Properties().apply { identityFile.inputStream().use { load(it) } }
            val email = props.getProperty("email")
            if (email.isNullOrBlank()) null else GoogleIdentity(email, props.getProperty("name") ?: email.substringBefore('@'))
        }
    } catch (e: Exception) {
        AppLog.w(TAG, "lecture du compte", e)
        null
    }

    private fun writeIdentity(identity: GoogleIdentity) {
        dataDir.mkdirs()
        val props = Properties().apply {
            setProperty("email", identity.email)
            setProperty("name", identity.displayName)
        }
        identityFile.outputStream().use { props.store(it, "FamilyPlanner : compte connecté") }
    }

    private companion object {
        const val TAG = "GoogleOAuthClient"
        const val USER = "user"
        const val MIN_VALIDITY_S = 60L
        const val USERINFO_URL = "https://openidconnect.googleapis.com/v1/userinfo"
        val SCOPES = listOf("openid", "email", "profile", SCOPE_CALENDAR)
    }
}
