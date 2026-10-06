package com.familyplanner.di

import android.util.Log
import com.familyplanner.BuildConfig
import com.familyplanner.data.repository.ConfigRepository
import com.familyplanner.data.repository.ConfigRepositoryImpl
import com.familyplanner.data.repository.GoogleCalendarRepository
import com.familyplanner.data.repository.GoogleCalendarRepositoryImpl
import com.familyplanner.data.repository.TokenRefreshCallback
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.json.gson.GsonFactory
import com.google.api.services.calendar.Calendar
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject
import javax.inject.Qualifier
import javax.inject.Singleton

// ---------------------------------------------------------------------------
// DelegatingTokenRefreshCallback — Singleton holder pour TokenRefreshCallback
// ---------------------------------------------------------------------------

/**
 * Implémentation Singleton de [TokenRefreshCallback] utilisant le pattern "delegate holder".
 *
 * Permet d'injecter un [TokenRefreshCallback] dans des Singletons (comme
 * [GoogleCalendarRepositoryImpl]) tout en déléguant la logique réelle à [AuthViewModel]
 * (scope Activity), sans violer les contraintes de scope Hilt.
 *
 * **Utilisation :**
 * ```kotlin
 * // Dans AuthViewModel (après init), injecter DelegatingTokenRefreshCallback et appeler :
 * delegatingCallback.setDelegate(this)
 * ```
 */
@Singleton
class DelegatingTokenRefreshCallback @Inject constructor() : TokenRefreshCallback {

    @Volatile
    private var delegate: TokenRefreshCallback? = null

    /** Enregistre le vrai callback (depuis AuthViewModel). Thread-safe. */
    fun setDelegate(callback: TokenRefreshCallback) {
        delegate = callback
        Log.d("DelegatingCallback", "delegate enregistré : ${callback.javaClass.simpleName}")
    }

    /** Retire le callback (à appeler lors de la déconnexion). */
    fun clearDelegate() {
        delegate = null
    }

    override suspend fun refreshToken(): String? {
        return delegate?.refreshToken() ?: run {
            Log.w("DelegatingCallback", "refreshToken appelé mais aucun delegate enregistré")
            null
        }
    }
}

// ---------------------------------------------------------------------------
// Qualifier — Web Client ID (OAuth2)
// ---------------------------------------------------------------------------

/**
 * Qualifier Hilt pour injecter le Web Client ID OAuth2 de Google.
 *
 * Le Web Client ID ressemble à : "XXXXXXX.apps.googleusercontent.com"
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class WebClientId

// ---------------------------------------------------------------------------
// AppModule — Fournisseurs Hilt (SingletonComponent)
// ---------------------------------------------------------------------------

/**
 * Module Hilt principal de FamilyPlanner.
 *
 * Fournit :
 * - [Calendar] : client Google Calendar API
 * - [GoogleCalendarRepository] : via [GoogleCalendarRepositoryImpl]
 * - [ConfigRepository] : via [ConfigRepositoryImpl]
 * - [TokenRefreshCallback] : délégué à [AuthViewModel]
 * - Le Web Client ID OAuth2
 */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    // -----------------------------------------------------------------------
    // Google Calendar Service
    // -----------------------------------------------------------------------

    /**
     * Fournit le client Google Calendar API authentifié via [BearerTokenInitializer].
     *
     * Le [BearerTokenInitializer] lit le token OAuth2 depuis [AccessTokenHolder] au moment
     * de chaque requête HTTP. Ainsi, le client Calendar est créé une seule fois (Singleton),
     * mais le token est injecté dynamiquement à chaque appel — compatible avec les refresh.
     *
     * **Flux d'authentification :**
     * 1. AuthViewModel récupère l'access_token OAuth2 (voir [AccessTokenHolder.update]).
     * 2. [BearerTokenInitializer.initialize] ajoute `Authorization: Bearer <token>` à chaque requête.
     * 3. Sur HTTP 401, [GoogleCalendarRepositoryImpl] rappelle [TokenRefreshCallback.refreshToken],
     *    qui met à jour [AccessTokenHolder] via AuthViewModel.
     * 4. La requête suivante repart avec le nouveau token automatiquement.
     */
    @Provides
    @Singleton
    fun provideGoogleCalendarService(
        bearerTokenInitializer: BearerTokenInitializer
    ): Calendar {
        // NetHttpTransport utilise le magasin de certificats d'Android.
        // Ne pas utiliser GoogleNetHttpTransport.newTrustedTransport() : déprécié, et il plante
        // sur Android (« KeyStore JKS not found »).
        val httpTransport = NetHttpTransport()
        val jsonFactory   = GsonFactory.getDefaultInstance()

        return Calendar.Builder(
            httpTransport,
            jsonFactory,
            bearerTokenInitializer   // Injecte le Bearer token à chaque requête HTTP
        )
            .setApplicationName("FamilyPlanner")
            .build()
    }

    // -----------------------------------------------------------------------
    // Web Client ID
    // -----------------------------------------------------------------------

    /**
     * Web Client ID OAuth2, injecté à la compilation depuis `local.properties` :
     *
     * ```
     * WEB_CLIENT_ID=123456789-abcdef.apps.googleusercontent.com
     * ```
     *
     * Valeur à récupérer dans la console Google Cloud → APIs & Services → Credentials →
     * client OAuth de type « Web application » (voir README). Si elle est absente, le build
     * affiche un avertissement et la connexion Google échoue.
     */
    @Provides
    @WebClientId
    fun provideWebClientId(): String = BuildConfig.WEB_CLIENT_ID
}

// ---------------------------------------------------------------------------
// RepositoryModule — Bindings interfaces → implémentations
// ---------------------------------------------------------------------------

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    /**
     * Lie [GoogleCalendarRepositoryImpl] à l'interface [GoogleCalendarRepository].
     */
    @Binds
    @Singleton
    abstract fun bindGoogleCalendarRepository(
        impl: GoogleCalendarRepositoryImpl
    ): GoogleCalendarRepository

    /**
     * Lie [ConfigRepositoryImpl] à l'interface [ConfigRepository].
     */
    @Binds
    @Singleton
    abstract fun bindConfigRepository(
        impl: ConfigRepositoryImpl
    ): ConfigRepository

    /**
     * Fournit un [TokenRefreshCallback] no-op par défaut au scope Singleton.
     *
     * Note d'architecture : [TokenRefreshCallback] est implémentée par [AuthViewModel]
     * (scope Activity), mais [GoogleCalendarRepositoryImpl] est un Singleton. Pour éviter
     * une violation de scope Hilt, on utilise un [DelegatingTokenRefreshCallback] (holder)
     * qui délègue à l'implémentation active.
     *
     * En production, appeler [DelegatingTokenRefreshCallback.setDelegate] depuis AuthViewModel
     * après sa création pour brancher le vrai callback.
     */
    @Binds
    @Singleton
    abstract fun bindTokenRefreshCallback(
        impl: DelegatingTokenRefreshCallback
    ): TokenRefreshCallback
}
