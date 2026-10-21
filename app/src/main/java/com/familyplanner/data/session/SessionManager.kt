package com.familyplanner.data.session

import com.familyplanner.AppLog
import com.familyplanner.data.google.ApiResult
import com.familyplanner.data.google.ErrorKind
import com.familyplanner.data.model.AppConfig
import com.familyplanner.data.model.CalendarRole
import com.familyplanner.data.model.FamilyCandidate
import com.familyplanner.data.model.Session
import com.familyplanner.data.planning.PlanningStore
import com.familyplanner.data.repository.AuthService
import com.familyplanner.data.repository.AuthorizeResult
import com.familyplanner.data.repository.ConfigRepository
import com.familyplanner.data.repository.GoogleCalendarRepository
import com.familyplanner.data.repository.IdentityResult
import com.familyplanner.platform.ConsentRequest
import com.familyplanner.platform.ConsentResponse
import com.familyplanner.platform.UiContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** États de l'application, de la connexion jusqu'à la famille prête (§7.3). */
sealed class AuthState {
    object Idle : AuthState()
    object Loading : AuthState()
    data class NeedsCalendarPermission(val pendingIntent: ConsentRequest) : AuthState()
    /** Aucune famille trouvée → écran Créer / Rejoindre. */
    data class NoFamily(val email: String) : AuthState()
    /** Famille(s) trouvée(s) : l'utilisateur choisit et confirme, même s'il n'y en a qu'une (§8.1). */
    data class ChooseFamily(val candidates: List<FamilyCandidate>) : AuthState()
    /** Config trouvée mais pas de USER_DEF pour ce compte. */
    data class WaitingInvitation(val email: String) : AuthState()
    /** `META.setupCompleted == false`, ou création d'une famille en cours (admin). */
    data class SetupIncomplete(val isAdmin: Boolean) : AuthState()
    data class Ready(val session: Session, val offline: Boolean) : AuthState()
    data class Error(val message: String, val retryable: Boolean) : AuthState()
}

/**
 * Connexion et résolution de la famille (§7.2, §8.1). Singleton : la session est partagée par
 * tous les écrans et ne recharge la configuration qu'à la demande.
 *
 * Ordre imposé : identité → token Calendar → recherche de la famille. Aucun appel à l'API n'est
 * fait sans token (B02), et une erreur n'est jamais prise pour « aucune famille » (B03).
 */
@Singleton
class SessionManager @Inject constructor(
    private val connectivity: DeviceConnectivity,
    private val auth: AuthService,
    private val configRepository: ConfigRepository,
    private val calendarRepository: GoogleCalendarRepository,
    private val preferences: PreferencesStore,
    private val offlineSource: OfflineSessionSource,
    private val planningStore: PlanningStore
) {
    private val _state = MutableStateFlow<AuthState>(AuthState.Loading)
    val state: StateFlow<AuthState> = _state.asStateFlow()

    private val _config = MutableStateFlow<AppConfig?>(null)
    /** Configuration de la famille courante (aussi pendant l'assistant). */
    val config: StateFlow<AppConfig?> = _config.asStateFlow()

    val email: String? get() = auth.currentIdentity?.email
    val displayName: String? get() = auth.currentIdentity?.displayName

    private var started = false

    /** Connexion silencieuse au démarrage (une seule fois par processus). */
    suspend fun start(activityContext: UiContext) {
        if (started) return
        started = true
        _state.value = AuthState.Loading
        when (auth.signIn(activityContext, silent = true)) {
            is IdentityResult.Success -> authorizeAndResolve()
            // Démarrage sans réseau : dernière session connue, en lecture seule (§11).
            else -> if (!connectivity.isOnline() && tryOffline()) Unit
                    else _state.value = AuthState.Idle
        }
    }

    suspend fun signIn(activityContext: UiContext) {
        _state.value = AuthState.Loading
        when (val identity = auth.signIn(activityContext, silent = false)) {
            is IdentityResult.Success -> authorizeAndResolve()
            IdentityResult.NotSignedIn -> _state.value = AuthState.Idle
            is IdentityResult.Error -> _state.value = AuthState.Error(identity.message, retryable = true)
        }
    }

    private suspend fun authorizeAndResolve() {
        when (val result = auth.authorize()) {
            AuthorizeResult.Granted -> resolveFamily()
            is AuthorizeResult.NeedsConsent -> _state.value = AuthState.NeedsCalendarPermission(result.pendingIntent)
            is AuthorizeResult.Error -> {
                // Pas de réseau : on tente l'affichage hors ligne avec la session en cache.
                if (!tryOffline()) _state.value = AuthState.Error(result.message, retryable = true)
            }
        }
    }

    suspend fun onConsentResult(data: ConsentResponse?) {
        _state.value = AuthState.Loading
        when (val result = auth.handleConsentResult(data)) {
            AuthorizeResult.Granted -> resolveFamily()
            is AuthorizeResult.NeedsConsent -> _state.value = AuthState.NeedsCalendarPermission(result.pendingIntent)
            is AuthorizeResult.Error -> _state.value = AuthState.Error(result.message, retryable = true)
        }
    }

    /** Relance complète (bouton « Réessayer »). */
    suspend fun retry() {
        _state.value = AuthState.Loading
        if (auth.currentIdentity == null) _state.value = AuthState.Idle else authorizeAndResolve()
    }

    /**
     * §8.1 : famille mémorisée, sinon recherche par marqueur. Une famille découverte n'est jamais
     * chargée sans confirmation, même seule : n'importe quel compte Google peut partager un agenda
     * portant le marqueur, et l'utilisateur doit reconnaître son créateur.
     */
    suspend fun resolveFamily() {
        _state.value = AuthState.Loading
        val remembered = preferences.configCalendarId()
        if (remembered != null) {
            loadFamily(remembered)
            return
        }
        when (val found = configRepository.discoverFamilies()) {
            is ApiResult.Err -> fail(found)
            is ApiResult.Ok -> _state.value =
                if (found.value.isEmpty()) AuthState.NoFamily(email.orEmpty()) else AuthState.ChooseFamily(found.value)
        }
    }

    suspend fun chooseFamily(candidate: FamilyCandidate) = loadFamily(candidate.configCalendarId)

    /** Recherche par marqueur, utilisée par « Rejoindre une famille ». */
    suspend fun discoverFamilies(): ApiResult<List<FamilyCandidate>> = configRepository.discoverFamilies()

    /** Code d'invitation = ID de l'agenda de config (§8.2). La famille trouvée est à confirmer. */
    suspend fun joinWithCode(code: String): ApiResult<FamilyCandidate> {
        val joined = configRepository.joinWithCode(code)
        if (joined is ApiResult.Ok) _state.value = AuthState.ChooseFamily(listOf(joined.value))
        return joined
    }

    /** « Créer une famille » : l'assistant démarre sans configuration. */
    suspend fun startFamilyCreation() {
        preferences.setConfigCalendarId(null)
        _config.value = null
        _state.value = AuthState.SetupIncomplete(isAdmin = true)
    }

    fun backToFamilyChoice() {
        _state.value = AuthState.NoFamily(email.orEmpty())
    }

    /** Mise à jour de la config pendant l'assistant. */
    fun setConfig(config: AppConfig) {
        _config.value = config
    }

    suspend fun rememberFamily(configCalendarId: String) = preferences.setConfigCalendarId(configCalendarId)

    private suspend fun loadFamily(configCalendarId: String) {
        _state.value = AuthState.Loading
        val loaded = configRepository.loadConfig(configCalendarId)
        if (loaded is ApiResult.Err && loaded.error.detail == ConfigRepository.META_MISSING) {
            // Assistant interrompu juste après la création de l'agenda de config : on le reprend.
            preferences.setConfigCalendarId(configCalendarId)
            _config.value = null
            _state.value = AuthState.SetupIncomplete(isAdmin = true)
            return
        }
        if (loaded is ApiResult.Err) {
            // Famille mémorisée devenue inaccessible (retrait, suppression) : on l'oublie et on
            // recherche à nouveau, sans jamais créer de famille.
            if (loaded.error.kind == ErrorKind.NOT_FOUND || loaded.error.kind == ErrorKind.FORBIDDEN) {
                preferences.setConfigCalendarId(null)
                when (val found = configRepository.discoverFamilies()) {
                    is ApiResult.Ok -> _state.value =
                        if (found.value.isEmpty()) AuthState.NoFamily(email.orEmpty()) else AuthState.ChooseFamily(found.value)
                    is ApiResult.Err -> fail(found)
                }
                return
            }
            fail(loaded)
            return
        }
        val config = (loaded as ApiResult.Ok).value
        preferences.setConfigCalendarId(configCalendarId)
        _config.value = config

        val user = config.userByEmail(email.orEmpty())
        if (user == null) {
            _state.value = AuthState.WaitingInvitation(email.orEmpty())
            return
        }
        val session = computeSession(config) ?: return
        _state.value = if (config.meta.setupCompleted) {
            offlineSource.saveSession(config, session)
            AuthState.Ready(session, offline = false)
        } else {
            AuthState.SetupIncomplete(session.isAdmin)
        }
    }

    /**
     * Droits effectifs = rôles de `calendarList` (§6.1). Les calendriers partagés mais absents de
     * la liste y sont ajoutés (§4.2), avec la couleur de la config.
     */
    private suspend fun computeSession(config: AppConfig): Session? {
        val list = calendarRepository.listMyCalendars()
        if (list is ApiResult.Err) {
            fail(list)
            return null
        }
        val byId = (list as ApiResult.Ok).value.associateBy { it.googleCalendarId }
        val access = mutableMapOf<String, CalendarRole>()
        coroutineScope {
            config.calendars.map { calendar ->
                async {
                    val listed = byId[calendar.googleCalendarId]
                    if (listed?.role != null) {
                        if (!listed.backgroundColor.equals(calendar.color, ignoreCase = true) || listed.hidden) {
                            calendarRepository.subscribe(calendar.googleCalendarId, calendar.color, hidden = false)
                        }
                        calendar.googleCalendarId to listed.role
                    } else {
                        // Partagé via l'API mais pas encore dans la liste (invitation non ouverte).
                        val subscribed = calendarRepository.subscribe(calendar.googleCalendarId, calendar.color, hidden = false)
                        subscribed.getOrNull()?.role?.let { calendar.googleCalendarId to it }
                    }
                }
            }.awaitAll().filterNotNull().toMap(access)

            // Agendas techniques : config masquée, congés collectifs visibles.
            if (byId[config.configCalendarId]?.hidden == false) {
                calendarRepository.subscribe(config.configCalendarId, null, hidden = true)
            }
            if (byId[config.meta.holidaysCalId] == null) {
                calendarRepository.subscribe(config.meta.holidaysCalId, null, hidden = false)
            }
        }
        val user = config.userByEmail(email.orEmpty()) ?: return null
        val isAdmin = byId[config.configCalendarId]?.role == CalendarRole.OWNER
        return Session(user, isAdmin, access)
    }

    /** Rechargement de la config et des droits (admin, ou après un 403/404 inattendu). */
    suspend fun reload(): ApiResult<AppConfig> {
        val configId = _config.value?.configCalendarId ?: preferences.configCalendarId()
            ?: return ApiResult.Err(com.familyplanner.data.google.ApiError(ErrorKind.NOT_FOUND))
        val loaded = configRepository.loadConfig(configId)
        if (loaded is ApiResult.Ok) {
            _config.value = loaded.value
            val current = _state.value
            if (current is AuthState.Ready) {
                computeSession(loaded.value)?.let {
                    offlineSource.saveSession(loaded.value, it)
                    _state.value = AuthState.Ready(it, offline = false)
                }
            }
        }
        return loaded
    }

    /** Session courante, si la famille est prête. */
    val session: Session? get() = (_state.value as? AuthState.Ready)?.session

    private suspend fun fail(result: ApiResult.Err) {
        AppLog.w(TAG, "résolution de la famille : ${result.error}")
        if (result.error.kind == ErrorKind.NETWORK && tryOffline()) return
        _state.value = AuthState.Error(result.error.userMessage, retryable = true)
    }

    /** Hors ligne : session et config du dernier chargement réussi (§11). */
    private suspend fun tryOffline(): Boolean {
        val cached = offlineSource.loadSession() ?: return false
        _config.value = cached.first
        _state.value = AuthState.Ready(cached.second, offline = true)
        return true
    }

    /** Retour en ligne : rechargement complet et retrait du bandeau. */
    suspend fun goOnline() {
        when (val current = _state.value) {
            is AuthState.Error -> retry()
            is AuthState.Ready -> if (current.offline) {
                if (auth.currentIdentity == null) {
                    _state.value = AuthState.Idle
                } else if (auth.authorize() is AuthorizeResult.Granted) {
                    // Rechargement sans repasser par l'écran de chargement : l'écran affiché reste.
                    val configId = _config.value?.configCalendarId ?: preferences.configCalendarId()
                    val config = configId?.let { configRepository.loadConfig(it).getOrNull() }
                    val session = config?.takeIf { it.userByEmail(email.orEmpty()) != null }?.let { computeSession(it) }
                    if (config != null && session != null) {
                        _config.value = config
                        offlineSource.saveSession(config, session)
                        _state.value = AuthState.Ready(session, offline = false)
                    } else if (configId != null) loadFamily(configId) else resolveFamily()
                }
            }
            else -> Unit
        }
    }

    /** Perte du réseau : la famille reste affichée, en lecture seule (§11). */
    fun goOffline() {
        val current = _state.value as? AuthState.Ready ?: return
        if (!current.offline) _state.value = current.copy(offline = true)
    }

    /**
     * « Changer de famille » : la famille mémorisée et le cache local (une seule famille à la
     * fois) sont effacés, puis les familles accessibles sont proposées. Le compte Google et
     * l'autorisation Agenda sont conservés.
     */
    suspend fun switchFamily() {
        _state.value = AuthState.Loading
        preferences.clearFamily()
        offlineSource.clear()
        planningStore.clear()
        _config.value = null
        resolveFamily()
    }

    /** Déconnexion : identifiants, cache local et famille mémorisée effacés (§7.2). */
    suspend fun signOut() {
        auth.signOut()
        preferences.clear()
        offlineSource.clear()
        planningStore.clear()
        _config.value = null
        _state.value = AuthState.Idle
    }

    private companion object {
        const val TAG = "SessionManager"
    }
}

/** Persistance de la session pour le mode hors ligne (implémentée par le cache local, §11). */
interface OfflineSessionSource {
    suspend fun saveSession(config: AppConfig, session: Session)
    suspend fun loadSession(): Pair<AppConfig, Session>?
    suspend fun clear()
}

/** État du réseau au démarrage, avant que le suivi de ses changements ne commence (§11). */
interface DeviceConnectivity {
    suspend fun isOnline(): Boolean
}
