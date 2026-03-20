package com.familyplanner.navigation

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.familyplanner.data.model.AppUser
import com.familyplanner.data.repository.ConfigRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

// =============================================================================
// NavigationIntent — événements de navigation
// =============================================================================

/**
 * Événements de navigation émis par [NavigationViewModel] après l'authentification.
 *
 * - [Idle]         : Aucune décision de navigation en cours.
 * - [GoToSetup]    : L'utilisateur est admin ET c'est le premier lancement → SetupWizard.
 * - [GoToCalendar] : L'utilisateur est connu → Calendrier mensuel.
 */
sealed class NavigationIntent {
    /** État initial — en attente d'authentification. */
    object Idle : NavigationIntent()

    /**
     * Premier lancement détecté : l'admin doit configurer l'application.
     *
     * @param adminUser Profil de l'administrateur nouvellement connecté.
     */
    data class GoToSetup(val adminUser: AppUser) : NavigationIntent()

    /**
     * Utilisateur déjà connu → aller directement au calendrier.
     *
     * @param user Profil de l'utilisateur authentifié.
     */
    data class GoToCalendar(val user: AppUser) : NavigationIntent()
}

// =============================================================================
// NavigationViewModel
// =============================================================================

private const val TAG = "NavigationViewModel"

/**
 * NavigationViewModel — Décide de la route post-authentification.
 *
 * Injecté dans [MainActivity] via Hilt. Interroge [ConfigRepository.isFirstLaunch]
 * pour distinguer :
 * - **Premier lancement** : admin → [NavigationIntent.GoToSetup]
 * - **Lancement normal**  : utilisateur connu → [NavigationIntent.GoToCalendar]
 *
 * ## Pourquoi un ViewModel séparé ?
 * - `AuthViewModel` sait QUI s'est connecté.
 * - `NavigationViewModel` sait OÙ aller ensuite (logique métier navigation).
 * - Séparation claire des responsabilités.
 * - Testable indépendamment.
 *
 * @param configRepository  Accès à la configuration FamilyPlanner (pour `isFirstLaunch`).
 */
@HiltViewModel
class NavigationViewModel @Inject constructor(
    private val configRepository: ConfigRepository
) : ViewModel() {

    private val _navigationIntent = MutableStateFlow<NavigationIntent>(NavigationIntent.Idle)

    /** Intention de navigation courante — observée par [MainActivity]. */
    val navigationIntent: StateFlow<NavigationIntent> = _navigationIntent.asStateFlow()

    // -------------------------------------------------------------------------
    // decideNavigation
    // -------------------------------------------------------------------------

    /**
     * Détermine la route à emprunter après l'authentification.
     *
     * Logique :
     * 1. Si [ConfigRepository.isFirstLaunch] → [NavigationIntent.GoToSetup] (admin seulement).
     * 2. Sinon → [NavigationIntent.GoToCalendar].
     *
     * Appelé depuis [MainActivity] lors du callback `onAuthenticated` d'[AuthScreen].
     *
     * @param user    Utilisateur authentifié (reçu depuis AuthScreen).
     * @param isAdmin Flag admin transmis par AuthScreen/AuthViewModel.
     */
    fun decideNavigation(user: AppUser, isAdmin: Boolean) {
        viewModelScope.launch {
            try {
                val firstLaunch = configRepository.isFirstLaunch()
                Log.d(TAG, "decideNavigation: isFirstLaunch=$firstLaunch, isAdmin=$isAdmin, user=${user.displayName}")

                _navigationIntent.value = when {
                    isAdmin && firstLaunch -> NavigationIntent.GoToSetup(user)
                    else                   -> NavigationIntent.GoToCalendar(user)
                }

            } catch (e: Exception) {
                Log.e(TAG, "decideNavigation: erreur lors de la vérification du premier lancement", e)
                // En cas d'erreur, on envoie quand même vers le calendrier
                // pour ne pas bloquer l'utilisateur
                _navigationIntent.value = NavigationIntent.GoToCalendar(user)
            }
        }
    }

    // -------------------------------------------------------------------------
    // resetIntent
    // -------------------------------------------------------------------------

    /**
     * Réinitialise l'intention de navigation après consommation.
     *
     * À appeler dans [MainActivity] juste après avoir navigué, pour éviter
     * que la navigation ne soit re-déclenchée lors d'une recomposition.
     */
    fun resetIntent() {
        _navigationIntent.value = NavigationIntent.Idle
        Log.d(TAG, "resetIntent: intention réinitialisée")
    }
}
