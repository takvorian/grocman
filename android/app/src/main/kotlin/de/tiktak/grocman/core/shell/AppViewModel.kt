package de.tiktak.grocman.core.shell

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.tiktak.grocman.core.i18n.TextRepository
import de.tiktak.grocman.core.i18n.Texts
import de.tiktak.grocman.core.navigation.AppFeature
import de.tiktak.grocman.core.security.AppLock
import de.tiktak.grocman.core.session.SessionManager
import de.tiktak.grocman.core.session.SessionState
import de.tiktak.grocman.core.storage.ColorSchemeChoice
import de.tiktak.grocman.core.storage.DeviceSettingsRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The root of the app: which screen the session allows, the texts of the chosen language, the colour scheme, the
 * registered features (A00.1, A00.2, A00.5, A00.9).
 */
@HiltViewModel
class AppViewModel @Inject constructor(
    private val session: SessionManager,
    texts: TextRepository,
    settings: DeviceSettingsRepository,
    val features: Set<@JvmSuppressWildcards AppFeature>,
) : ViewModel() {

    val sessionState: StateFlow<SessionState> = session.state

    val texts: StateFlow<Texts> = texts.texts

    val colorScheme: StateFlow<ColorSchemeChoice> = settings.settings
        .map { it.colorScheme }
        .stateIn(viewModelScope, SharingStarted.Eagerly, ColorSchemeChoice.SYSTEM)

    init {
        viewModelScope.launch {
            session.start()
            // Signed-in texts are refreshed by the session when it opens the token (also after unlocking).
            if (session.bearerToken() == null) {
                settings.current().serverAddress?.let { texts.refresh(it, signedIn = false) }
            }
        }
    }

    /** The hook for screens that must not re-lock while shown (A00.11). */
    fun keepUnlocked(): AppLock.KeepUnlocked = session.keepUnlocked()
}
