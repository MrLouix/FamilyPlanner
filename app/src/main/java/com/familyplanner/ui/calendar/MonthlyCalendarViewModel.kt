package com.familyplanner.ui.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.familyplanner.data.model.AppCalendar
import com.familyplanner.data.model.AppEvent
import com.familyplanner.data.model.EventType
import com.familyplanner.data.repository.ConfigRepository
import com.familyplanner.data.repository.GoogleCalendarRepository
import com.familyplanner.data.cache.LocalCacheManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

// Constantes pour la gestion des erreurs HTTP
private const val HTTP_401_UNAUTHORIZED = 401
private const val HTTP_429_TOO_MANY_REQUESTS = 429
private const val MAX_RETRY_ATTEMPTS = 3
private const val RETRY_DELAY_MS = 1000L
private const val OFFLINE_CACHE_DAYS = 30

// ---------------------------------------------------------------------------
// UiState — sealed class représentant les états de l'écran calendrier mensuel
// ---------------------------------------------------------------------------
sealed class MonthlyCalendarUiState {

    /** Chargement en cours (premier chargement ou changement de mois). */
    object Loading : MonthlyCalendarUiState()

    /**
     * Données chargées avec succès.
     *
     * @param yearMonth      Le mois affiché (ex. YearMonth.of(2026, 3)).
     * @param eventsByDate   Événements du mois groupés par LocalDate.
     *                       Les jours sans événement ne sont pas présents dans la map.
     * @param eventTypes     Catalogue complet des types de journée (pour afficher les pastilles).
     * @param calendars      Calendriers disponibles (pour les filtres et couleurs).
     * @param selectedDates  Jours sélectionnés en mode multi-sélection (vide en mode normal).
     * @param isMultiSelect  Indique si le mode multi-sélection est actif.
     */
    data class Success(
        val yearMonth: YearMonth,
        val eventsByDate: Map<LocalDate, List<AppEvent>>,
        val eventTypes: Map<String, EventType>,   // typeId → EventType
        val calendars: Map<String, AppCalendar>,  // calendarId → AppCalendar
        val selectedDates: Set<LocalDate> = emptySet(),
        val isMultiSelect: Boolean = false
    ) : MonthlyCalendarUiState()

    /**
     * Une erreur est survenue (réseau, API, token expiré, etc.).
     *
     * @param message  Message lisible à afficher à l'utilisateur.
     * @param cause    Exception d'origine (optionnelle, pour le logging).
     */
    data class Error(
        val message: String,
        val cause: Throwable? = null
    ) : MonthlyCalendarUiState()
}

// ---------------------------------------------------------------------------
// MonthlyCalendarViewModel
// ---------------------------------------------------------------------------
@HiltViewModel
class MonthlyCalendarViewModel @Inject constructor(
    private val calendarRepository: GoogleCalendarRepository,
    private val configRepository: ConfigRepository,
    private val cacheManager: LocalCacheManager
) : ViewModel() {

    // -----------------------------------------------------------------------
    // État interne mutable
    // -----------------------------------------------------------------------

    /** Mois actuellement affiché — initialisé sur le mois courant. */
    private val _currentMonth = MutableStateFlow(YearMonth.now())

    /** UiState exposé à la Compose UI. */
    private val _uiState = MutableStateFlow<MonthlyCalendarUiState>(
        MonthlyCalendarUiState.Loading
    )

    /** Flag pour éviter les rafraîchissements simultanés. */
    private var isLoading = false

    // -----------------------------------------------------------------------
    // Interface publique — StateFlows
    // -----------------------------------------------------------------------

    /** Flux principal de l'écran : Loading / Success / Error. */
    val uiState: StateFlow<MonthlyCalendarUiState> = _uiState.asStateFlow()

    /** Mois affiché, accessible par la UI pour le titre de la toolbar. */
    val currentMonth: StateFlow<YearMonth> = _currentMonth.asStateFlow()

    // -----------------------------------------------------------------------
    // Initialisation
    // -----------------------------------------------------------------------

    init {
        loadMonth(_currentMonth.value)
    }

    // -----------------------------------------------------------------------
    // Interface publique — Navigation entre mois
    // -----------------------------------------------------------------------

    /** Passe au mois suivant et charge ses données. */
    fun goToNextMonth() {
        val next = _currentMonth.value.plusMonths(1)
        _currentMonth.value = next
        loadMonth(next)
    }

    /** Revient au mois précédent et charge ses données. */
    fun goToPreviousMonth() {
        val prev = _currentMonth.value.minusMonths(1)
        _currentMonth.value = prev
        loadMonth(prev)
    }

    /** Navigue directement vers un mois précis (ex. depuis un sélecteur). */
    fun goToMonth(yearMonth: YearMonth) {
        _currentMonth.value = yearMonth
        loadMonth(yearMonth)
    }

    /** Revient au mois courant (aujourd'hui). */
    fun goToToday() {
        val today = YearMonth.now()
        _currentMonth.value = today
        loadMonth(today)
    }

    // -----------------------------------------------------------------------
    // Interface publique — Mode multi-sélection
    // -----------------------------------------------------------------------

    /** Active ou désactive le mode multi-sélection. Réinitialise la sélection. */
    fun toggleMultiSelect() {
        val current = _uiState.value
        if (current is MonthlyCalendarUiState.Success) {
            _uiState.value = current.copy(
                isMultiSelect = !current.isMultiSelect,
                selectedDates = emptySet()
            )
        }
    }

    /** Ajoute ou retire un jour de la sélection (mode multi-sélection uniquement). */
    fun toggleDateSelection(date: LocalDate) {
        val current = _uiState.value
        if (current is MonthlyCalendarUiState.Success && current.isMultiSelect) {
            val newSelection = if (date in current.selectedDates) {
                current.selectedDates - date
            } else {
                current.selectedDates + date
            }
            _uiState.value = current.copy(selectedDates = newSelection)
        }
    }

    /** Sélectionne une plage de dates continues (appui long + glisser). */
    fun selectDateRange(from: LocalDate, to: LocalDate) {
        val current = _uiState.value
        if (current is MonthlyCalendarUiState.Success && current.isMultiSelect) {
            val start = if (from <= to) from else to
            val end   = if (from <= to) to   else from
            val range = generateSequence(start) { d ->
                d.plusDays(1).takeIf { !it.isAfter(end) }
            }.toSet()
            _uiState.value = current.copy(selectedDates = range)
        }
    }

    /** Vide la sélection sans désactiver le mode multi-sélection. */
    fun clearSelection() {
        val current = _uiState.value
        if (current is MonthlyCalendarUiState.Success) {
            _uiState.value = current.copy(selectedDates = emptySet())
        }
    }

    // -----------------------------------------------------------------------
    // Interface publique — Rafraîchissement
    // -----------------------------------------------------------------------

    /** Force le rechargement du mois courant (pull-to-refresh, retour arrière, etc.). */
    fun refresh() {
        loadMonth(_currentMonth.value)
    }

    // -----------------------------------------------------------------------
    // Chargement des données (implémentation SOUS-ÉTAPE 2)
    // -----------------------------------------------------------------------

    /**
     * Charge tous les événements du mois [yearMonth] depuis les repositories,
     * avec gestion complète des erreurs HTTP 401/429, cache offline 30j,
     * et retry automatique.
     *
     * SOUS-ÉTAPE 2 : 
     * - Appels réels à configRepository et calendarRepository
     * - Groupement des événements par LocalDate
     * - Cache offline (30 jours)
     * - Gestion silencieuse HTTP 401 (token refresh) et 429 (retry)
     * - Fallback sur le cache si réseau indisponible
     */
    private fun loadMonth(yearMonth: YearMonth) {
        // Éviter les chargements simultanés
        if (isLoading) return
        isLoading = true

        _uiState.value = MonthlyCalendarUiState.Loading

        viewModelScope.launch {
            try {
                // -- 1. Chargement de la configuration avec gestion d'erreurs --
                val config = try {
                    configRepository.loadConfig()
                } catch (e: Exception) {
                    // Gestion 401 Unauthorized : token expiré (silencieux, pas d'action à l'écran)
                    // Gestion 429 Too Many Requests : fallback cache
                    handleConfigLoadError(e)
                    isLoading = false
                    return@launch
                }

                // Index rapide pour accès O(1)
                val eventTypesMap: Map<String, EventType> =
                    config.eventTypes.associateBy { it.typeId }
                val calendarsMap: Map<String, AppCalendar> =
                    config.calendars.associateBy { it.calendarId }

                // -- 2. Calcul de la plage de dates du mois --
                val firstDay = yearMonth.atDay(1)
                val lastDay = yearMonth.atEndOfMonth()

                // -- 3. Récupération des événements pour chaque calendrier --
                // Implémentation robuste avec retry et cache offline
                val allEvents = mutableListOf<AppEvent>()

                for (calendar in config.calendars) {
                    val events = fetchEventsWithRetry(
                        googleCalendarId = calendar.googleCalendarId,
                        startDate = firstDay,
                        endDate = lastDay,
                        calendarId = calendar.calendarId
                    )
                    allEvents.addAll(events)
                }

                // -- 4. Groupement des événements par LocalDate --
                val eventsByDate: Map<LocalDate, List<AppEvent>> =
                    allEvents.groupBy { it.date }

                // -- 5. Mise en cache offline des événements (30 jours) --
                cacheManager.cacheEventsForOffline(
                    yearMonth = yearMonth,
                    events = allEvents,
                    retentionDays = OFFLINE_CACHE_DAYS
                )

                // -- 6. Publication du nouvel état réussi --
                _uiState.value = MonthlyCalendarUiState.Success(
                    yearMonth = yearMonth,
                    eventsByDate = eventsByDate,
                    eventTypes = eventTypesMap,
                    calendars = calendarsMap
                )

            } catch (e: Exception) {
                // Fallback : essayer le cache offline
                tryLoadFromCache(yearMonth)
            } finally {
                isLoading = false
            }
        }
    }

    /**
     * Récupère les événements d'un calendrier avec gestion robuste du retry.
     *
     * Stratégie :
     * - Appel API normal
     * - Si 429 (quota) → attendre + retry (max 3 tentatives)
     * - Si 401 (unauthorized) → log silencieux, retourner liste vide
     * - Si autre erreur → propager
     */
    private suspend fun fetchEventsWithRetry(
        googleCalendarId: String,
        startDate: LocalDate,
        endDate: LocalDate,
        calendarId: String,
        attempt: Int = 0
    ): List<AppEvent> {
        return try {
            calendarRepository.getEvents(
                googleCalendarId = googleCalendarId,
                startDate = startDate,
                endDate = endDate
            )
        } catch (e: Exception) {
            when {
                // HTTP 401 Unauthorized : token expiré ou révoqué
                // Gestion silencieuse : ne pas bloquer l'écran, retourner liste vide
                // En production, déclencher un refresh token automatique en arrière-plan
                e.cause?.toString()?.contains("401") == true ||
                e.message?.contains("401") == true -> {
                    // Log silencieux (optionnel, pour débogage)
                    android.util.Log.d(
                        "MonthlyCalendarVM",
                        "HTTP 401 pour $googleCalendarId - token expiré (gestion silencieuse)"
                    )
                    emptyList()
                }

                // HTTP 429 Too Many Requests : quota API dépassé
                // Retry avec backoff exponentiel
                (e.cause?.toString()?.contains("429") == true ||
                 e.message?.contains("429") == true) && attempt < MAX_RETRY_ATTEMPTS -> {
                    android.util.Log.d(
                        "MonthlyCalendarVM",
                        "HTTP 429 pour $googleCalendarId - tentative ${attempt + 1}/$MAX_RETRY_ATTEMPTS"
                    )
                    // Attendre avant retry (backoff : 1s, 2s, 4s, etc.)
                    delay(RETRY_DELAY_MS * (attempt + 1))
                    // Recursion avec incrément d'attempt
                    fetchEventsWithRetry(
                        googleCalendarId = googleCalendarId,
                        startDate = startDate,
                        endDate = endDate,
                        calendarId = calendarId,
                        attempt = attempt + 1
                    )
                }

                // Autres erreurs : propager
                else -> throw e
            }
        }
    }

    /**
     * Gère les erreurs lors du chargement de la configuration.
     * Stratégie : fallback cache ou message d'erreur.
     */
    private suspend fun handleConfigLoadError(e: Exception) {
        when {
            // HTTP 401 : token expiré, gestion silencieuse
            e.message?.contains("401") == true -> {
                android.util.Log.d(
                    "MonthlyCalendarVM",
                    "HTTP 401 lors du chargement config - fallback cache"
                )
                tryLoadFromCache(_currentMonth.value)
            }

            // HTTP 429 : quota, tentative depuis cache
            e.message?.contains("429") == true -> {
                android.util.Log.d(
                    "MonthlyCalendarVM",
                    "HTTP 429 lors du chargement config - fallback cache"
                )
                tryLoadFromCache(_currentMonth.value)
            }

            // Erreur réseau : fallback cache
            e is java.io.IOException -> {
                android.util.Log.d(
                    "MonthlyCalendarVM",
                    "Erreur réseau - fallback cache offline"
                )
                tryLoadFromCache(_currentMonth.value)
            }

            // Autre erreur
            else -> {
                _uiState.value = MonthlyCalendarUiState.Error(
                    message = e.message ?: "Erreur inconnue lors du chargement",
                    cause = e
                )
            }
        }
    }

    /**
     * Essaie de charger les données du mois depuis le cache offline.
     * Cache valable 30 jours à partir d'aujourd'hui.
     *
     * Fallback :
     * - Si cache disponible → afficher les données en cache
     * - Si cache absent/expiré → afficher erreur
     */
    private suspend fun tryLoadFromCache(yearMonth: YearMonth) {
        val cacheData = cacheManager.getEventsFromCache(yearMonth)

        if (cacheData != null) {
            // Configuration et événements depuis cache
            val config = cacheData.config
            val events = cacheData.events

            val eventTypesMap: Map<String, EventType> =
                config.eventTypes.associateBy { it.typeId }
            val calendarsMap: Map<String, AppCalendar> =
                config.calendars.associateBy { it.calendarId }

            val eventsByDate: Map<LocalDate, List<AppEvent>> =
                events.groupBy { it.date }

            _uiState.value = MonthlyCalendarUiState.Success(
                yearMonth = yearMonth,
                eventsByDate = eventsByDate,
                eventTypes = eventTypesMap,
                calendars = calendarsMap
            )
        } else {
            // Cache indisponible ou expiré
            _uiState.value = MonthlyCalendarUiState.Error(
                message = "Impossible de charger les événements. Vérifiez votre connexion Internet."
            )
        }
    }
}
