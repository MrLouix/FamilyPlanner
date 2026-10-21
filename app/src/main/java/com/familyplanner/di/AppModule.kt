package com.familyplanner.di

import android.content.Context
import com.familyplanner.BuildConfig
import com.familyplanner.data.cache.CacheDir
import com.familyplanner.data.cache.LocalCacheManager
import com.familyplanner.data.cache.MonthCache
import com.familyplanner.data.session.AndroidDeviceConnectivity
import com.familyplanner.data.session.DeviceConnectivity
import com.familyplanner.data.session.OfflineSessionSource
import com.familyplanner.data.google.ApiCallExecutor
import com.familyplanner.data.google.TokenRefresher
import com.familyplanner.data.repository.AuthService
import com.familyplanner.data.repository.ConfigRepository
import com.familyplanner.data.repository.ConfigRepositoryImpl
import com.familyplanner.data.repository.GoogleCalendarRepository
import com.familyplanner.data.repository.GoogleCalendarRepositoryImpl
import com.google.api.client.http.javanet.NetHttpTransport
import com.google.api.client.json.gson.GsonFactory
import com.google.api.services.calendar.Calendar
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import java.io.File
import javax.inject.Qualifier
import javax.inject.Singleton

/** Web Client ID OAuth2, lu dans `local.properties` (voir README). */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class WebClientId

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    /**
     * Client Google Calendar unique. Le token est lu à chaque requête par
     * [BearerTokenInitializer] : un renouvellement ne demande pas de recréer le client.
     *
     * `NetHttpTransport` utilise le magasin de certificats d'Android.
     * `GoogleNetHttpTransport.newTrustedTransport()` est déprécié et plante sur Android.
     */
    @Provides
    @Singleton
    fun provideGoogleCalendarService(bearerTokenInitializer: BearerTokenInitializer): Calendar =
        Calendar.Builder(NetHttpTransport(), GsonFactory.getDefaultInstance(), bearerTokenInitializer)
            .setApplicationName("FamilyPlanner")
            .build()

    @Provides
    @Singleton
    fun provideApiCallExecutor(tokenRefresher: TokenRefresher): ApiCallExecutor =
        ApiCallExecutor(tokenRefresher, Dispatchers.IO)

    @Provides
    @WebClientId
    fun provideWebClientId(): String = BuildConfig.WEB_CLIENT_ID

    /** Lu à la première utilisation du cache, hors du thread principal ([LocalCacheManager]). */
    @Provides
    @CacheDir
    fun provideCacheDir(@ApplicationContext context: Context): File = File(context.filesDir, "cache")
}

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindGoogleCalendarRepository(impl: GoogleCalendarRepositoryImpl): GoogleCalendarRepository

    @Binds
    @Singleton
    abstract fun bindConfigRepository(impl: ConfigRepositoryImpl): ConfigRepository

    @Binds
    abstract fun bindTokenRefresher(impl: AuthService): TokenRefresher

    @Binds
    abstract fun bindOfflineSessionSource(impl: LocalCacheManager): OfflineSessionSource

    @Binds
    abstract fun bindMonthCache(impl: LocalCacheManager): MonthCache

    @Binds
    abstract fun bindDeviceConnectivity(impl: AndroidDeviceConnectivity): DeviceConnectivity
}
