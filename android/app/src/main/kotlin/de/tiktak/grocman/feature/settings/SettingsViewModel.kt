package de.tiktak.grocman.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.tiktak.grocman.core.i18n.Language
import de.tiktak.grocman.core.i18n.TextRepository
import de.tiktak.grocman.core.i18n.generated.TextKeys
import de.tiktak.grocman.core.security.LockDelay
import de.tiktak.grocman.core.session.SessionManager
import de.tiktak.grocman.core.storage.ColorSchemeChoice
import de.tiktak.grocman.core.storage.DeviceSettings
import de.tiktak.grocman.core.storage.DeviceSettingsRepository
import de.tiktak.grocman.core.ui.UiMessage
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the settings show (A01.6). */
data class SettingsUiState(
    val settings: DeviceSettings = DeviceSettings(),
    val languages: List<Language> = emptyList(),
    val unlockAvailable: Boolean = false,
    val message: UiMessage? = null,
    val busy: Boolean = false,
)

/**
 * The app's settings (A01.6): server (read-only), language, colour scheme, unlocking and lock time, sign-out.
 * Notifications, timer sound and outbox are added by the milestones that bring them.
 */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val session: SessionManager,
    private val settings: DeviceSettingsRepository,
    private val texts: TextRepository,
) : ViewModel() {

    private val local = MutableStateFlow(SettingsUiState(unlockAvailable = session.isUnlockAvailable()))

    val state: StateFlow<SettingsUiState> = combine(local, settings.settings) { state, current -> state.copy(settings = current) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, local.value)

    init {
        viewModelScope.launch {
            val languages = texts.selectableLanguages(settings.current().serverAddress)
            local.update { it.copy(languages = languages) }
        }
    }

    fun chooseLanguage(language: String) = run {
        val saved = session.chooseLanguage(language)
        local.update { it.copy(message = UiMessage.of(TextKeys.ANDROID_SETTINGS_LANGUAGE_NOT_SAVED).takeUnless { saved }) }
    }

    fun chooseColorScheme(choice: ColorSchemeChoice) = run { settings.setColorScheme(choice) }

    /** Switching on asks for the biometric once (A00.11). */
    fun setUnlockEnabled(enabled: Boolean) = run {
        val done = session.setUnlockEnabled(enabled)
        local.update { it.copy(message = UiMessage.of(TextKeys.ANDROID_UNLOCK_SETUP_FAILED).takeUnless { done }) }
    }

    fun chooseLockDelay(delay: LockDelay) = run { settings.setLockDelay(delay) }

    fun signOut() = run { session.signOut() }

    private fun run(action: suspend () -> Unit) {
        if (local.value.busy) {
            return
        }
        local.update { it.copy(busy = true, message = null) }
        viewModelScope.launch {
            action()
            local.update { it.copy(busy = false) }
        }
    }
}
