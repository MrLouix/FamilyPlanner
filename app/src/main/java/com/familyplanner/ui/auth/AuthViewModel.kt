package com.familyplanner.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.familyplanner.data.google.ApiResult
import com.familyplanner.data.google.ErrorKind
import com.familyplanner.data.model.FamilyCandidate
import com.familyplanner.data.session.AuthState
import com.familyplanner.data.session.SessionManager
import com.familyplanner.platform.ConsentResponse
import com.familyplanner.platform.UiContext
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** État de l'écran Créer / Rejoindre. */
data class JoinUiState(
    val busy: Boolean = false,
    val message: String? = null,
    /** Famille déjà accessible : avertissement avant de créer une seconde famille (§8.2). */
    val existingFamily: FamilyCandidate? = null,
    val confirmCreate: Boolean = false
)

/** Connexion, autorisation et résolution de la famille (§13.4) ; la logique est dans [SessionManager]. */
@HiltViewModel
class AuthViewModel @Inject constructor(
    private val session: SessionManager
) : ViewModel() {

    val state: StateFlow<AuthState> = session.state

    private val _join = MutableStateFlow(JoinUiState())
    val join: StateFlow<JoinUiState> = _join.asStateFlow()

    fun start(activityContext: UiContext) = viewModelScope.launch { session.start(activityContext) }

    fun signIn(activityContext: UiContext) = viewModelScope.launch { session.signIn(activityContext) }

    fun onConsentResult(data: ConsentResponse?) = viewModelScope.launch { session.onConsentResult(data) }

    fun retry() = viewModelScope.launch { session.retry() }

    fun signOut() = viewModelScope.launch {
        _join.value = JoinUiState()
        session.signOut()
    }

    fun switchFamily() = viewModelScope.launch {
        _join.value = JoinUiState()
        session.switchFamily()
    }

    /** Compte connecté, pour reconnaître les familles qu'il a lui-même créées. */
    val email: String? get() = session.email

    fun chooseFamily(candidate: FamilyCandidate) = viewModelScope.launch { session.chooseFamily(candidate) }

    /** Aucune des familles proposées n'est la bonne : retour à Créer / Rejoindre. */
    fun declineFamilies() {
        _join.value = JoinUiState()
        session.backToFamilyChoice()
    }

    fun checkAgain() = viewModelScope.launch { session.resolveFamily() }

    /** « Rejoindre » : relance la recherche par marqueur (invitation acceptée par e-mail). */
    fun searchFamily() = viewModelScope.launch {
        _join.value = JoinUiState(busy = true)
        when (val found = session.discoverFamilies()) {
            is ApiResult.Ok ->
                if (found.value.isEmpty()) {
                    _join.value = JoinUiState(message = "Aucune famille trouvée pour ${session.email}. Collez le code d'invitation reçu de l'administrateur.")
                } else {
                    _join.value = JoinUiState()
                    session.resolveFamily()
                }
            is ApiResult.Err -> _join.value = JoinUiState(message = found.error.userMessage)
        }
    }

    fun joinWithCode(code: String) = viewModelScope.launch {
        _join.value = JoinUiState(busy = true)
        when (val joined = session.joinWithCode(code)) {
            is ApiResult.Ok -> _join.value = JoinUiState()
            is ApiResult.Err -> _join.value = JoinUiState(
                message = when (joined.error.kind) {
                    ErrorKind.NOT_FOUND, ErrorKind.FORBIDDEN ->
                        "Aucune invitation trouvée pour ${session.email}. Vérifiez avec l'administrateur qu'il vous a invité avec cette adresse."
                    else -> joined.error.userMessage
                }
            )
        }
    }

    /** « Créer » : on vérifie d'abord qu'aucune famille n'est déjà accessible. */
    fun requestCreate() = viewModelScope.launch {
        _join.value = JoinUiState(busy = true)
        when (val found = session.discoverFamilies()) {
            is ApiResult.Ok ->
                if (found.value.isEmpty()) {
                    _join.value = JoinUiState()
                    session.startFamilyCreation()
                } else {
                    _join.value = JoinUiState(existingFamily = found.value.first(), confirmCreate = true)
                }
            is ApiResult.Err -> _join.value = JoinUiState(message = found.error.userMessage)
        }
    }

    fun confirmCreate() = viewModelScope.launch {
        _join.value = JoinUiState()
        session.startFamilyCreation()
    }

    fun joinExisting(candidate: FamilyCandidate) {
        _join.value = JoinUiState()
        chooseFamily(candidate)
    }

    fun dismissCreateWarning() {
        _join.value = JoinUiState()
    }
}
