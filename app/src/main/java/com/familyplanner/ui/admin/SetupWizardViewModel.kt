package com.familyplanner.ui.admin

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.familyplanner.data.google.ApiResult
import com.familyplanner.data.model.AppConfig
import com.familyplanner.data.model.AppUser
import com.familyplanner.data.model.CalendarRole
import com.familyplanner.data.model.EventType
import com.familyplanner.data.repository.ConfigRepository
import com.familyplanner.data.repository.FamilyAdminService
import com.familyplanner.data.session.PreferencesStore
import com.familyplanner.data.session.SessionManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class WizardState(
    val step: Int = 1,
    val familyName: String = "",
    val config: AppConfig? = null,
    val busyMessage: String? = null,
    val error: String? = null,
    val info: String? = null
) {
    val busy: Boolean get() = busyMessage != null
}

/**
 * Assistant de création, reprenable et idempotent (§8.3) : chaque étape réutilise ce qui existe
 * déjà. `META.setupCompleted` ne passe à `true` qu'à la dernière étape.
 */
@HiltViewModel
class SetupWizardViewModel @Inject constructor(
    private val session: SessionManager,
    private val configRepository: ConfigRepository,
    private val admin: FamilyAdminService,
    private val preferences: PreferencesStore
) : ViewModel() {

    private val _state = MutableStateFlow(initialState())
    val state: StateFlow<WizardState> = _state.asStateFlow()

    val myEmail: String get() = session.email.orEmpty()

    /** Reprise : l'étape est déduite de ce qui existe déjà dans la config. */
    private fun initialState(): WizardState {
        val config = session.config.value ?: return WizardState()
        return WizardState(step = resumeStep(config), familyName = config.meta.familyName, config = config)
    }

    private fun resumeStep(config: AppConfig) = when {
        config.calendars.isEmpty() -> 3
        config.eventTypes.isEmpty() -> 4
        else -> 5
    }

    fun setFamilyName(name: String) = _state.update { it.copy(familyName = name.take(40)) }

    fun cancelCreation() = session.backToFamilyChoice()

    fun goTo(step: Int) = _state.update { it.copy(step = step, error = null, info = null) }

    /** Étape 2 : agendas techniques, META et admin. Relançable sans doublon. */
    fun createInfrastructure() = viewModelScope.launch {
        val name = _state.value.familyName.trim()
        _state.update { it.copy(step = 2, busyMessage = "Création des agendas…", error = null) }
        val me = AppUser(UUID.randomUUID().toString(), session.displayName ?: myEmail.substringBefore('@'), myEmail)
        val result = configRepository.createInfrastructure(
            familyName = name,
            admin = me,
            existingConfigCalendarId = _state.value.config?.configCalendarId ?: preferences.configCalendarId(),
            onConfigCalendarCreated = { session.rememberFamily(it) }
        )
        when (result) {
            is ApiResult.Ok -> {
                session.rememberFamily(result.value)
                if (reload(result.value)) {
                    _state.update { it.copy(busyMessage = null, info = "Agendas créés avec succès") }
                }
            }
            is ApiResult.Err -> _state.update { it.copy(busyMessage = null, error = result.error.userMessage) }
        }
    }

    private suspend fun reload(configId: String? = _state.value.config?.configCalendarId): Boolean {
        configId ?: return false
        return when (val loaded = configRepository.loadConfig(configId)) {
            is ApiResult.Ok -> {
                session.setConfig(loaded.value)
                _state.update { it.copy(config = loaded.value) }
                true
            }
            is ApiResult.Err -> {
                _state.update { it.copy(busyMessage = null, error = loaded.error.userMessage) }
                false
            }
        }
    }

    private fun run(message: String, block: suspend (AppConfig) -> String?) = viewModelScope.launch {
        val config = _state.value.config ?: return@launch
        _state.update { it.copy(busyMessage = message, error = null, info = null) }
        val error = block(config)
        reload()
        _state.update { it.copy(busyMessage = null, error = error ?: it.error) }
    }

    fun addCalendar(name: String, color: String) = run("Création du calendrier…") { config ->
        admin.createCalendar(config, name, color, otherAdminEmails = emptyList()).errorOrNull()?.userMessage
    }

    fun addType(label: String, color: String) = run("Création du type…") { config ->
        configRepository.saveEventType(config.configCalendarId, EventType(UUID.randomUUID().toString(), label, color, active = true))
            .errorOrNull()?.userMessage
    }

    fun deleteType(type: EventType) = run("Suppression du type…") { config ->
        configRepository.deleteEventType(config.configCalendarId, type.typeId).errorOrNull()?.userMessage
    }

    fun inviteMember(name: String, email: String, isAdmin: Boolean, roles: Map<String, CalendarRole?>) =
        run("Invitation de $name…") { config ->
            when (val result = admin.saveMember(config, AppUser(UUID.randomUUID().toString(), name, email), isAdmin, roles)) {
                is ApiResult.Err -> result.error.userMessage
                is ApiResult.Ok -> result.value.takeIf { it.isNotEmpty() }
                    ?.let { "Partages en échec : ${it.joinToString()}. Réessayez depuis Administration > Membres." }
            }
        }

    /** Dernière étape : la famille est prête. */
    fun finish() = viewModelScope.launch {
        val config = _state.value.config ?: return@launch
        _state.update { it.copy(busyMessage = "Finalisation…", error = null) }
        when (val saved = configRepository.saveMeta(config.configCalendarId, config.meta.copy(setupCompleted = true))) {
            is ApiResult.Ok -> session.resolveFamily()
            is ApiResult.Err -> _state.update { it.copy(busyMessage = null, error = saved.error.userMessage) }
        }
    }

    companion object {
        /** Suggestions modifiables de l'étape 4. */
        val SUGGESTED_TYPES = listOf("Travail" to "#4285F4", "Télétravail" to "#34A853", "Congé" to "#FBBC05")
    }
}
