package de.tiktak.grocman.feature.unlock

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.tiktak.grocman.core.i18n.TextKey
import de.tiktak.grocman.core.i18n.generated.TextKeys
import de.tiktak.grocman.core.session.SessionManager
import de.tiktak.grocman.core.session.UnlockResult
import de.tiktak.grocman.core.ui.UiMessage
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class UnlockUiState(val busy: Boolean = false, val message: UiMessage? = null)

/** The lock screen and the offer after the first sign-in (A00.11, A01.1). */
@HiltViewModel
class UnlockViewModel @Inject constructor(private val session: SessionManager) : ViewModel() {

    private val mutableState = MutableStateFlow(UnlockUiState())
    val state: StateFlow<UnlockUiState> = mutableState.asStateFlow()

    /** Opens the system dialog; when it is dismissed the app stays locked and says so. */
    fun unlock() = runBusy {
        val result = session.unlock()
        mutableState.value = UnlockUiState(message = messageOf(result)?.let { UiMessage.of(it) })
    }

    /** H3: each reason has its own explanation; a successful unlock or sign-out needs none. */
    private fun messageOf(result: UnlockResult): TextKey? = when (result) {
        UnlockResult.UNLOCKED, UnlockResult.SIGNED_OUT -> null
        UnlockResult.CANCELLED -> TextKeys.ANDROID_UNLOCK_FAILED
        UnlockResult.LOCKED_OUT_TEMPORARILY -> TextKeys.ANDROID_UNLOCK_LOCKED_OUT_TEMPORARILY
        UnlockResult.LOCKED_OUT -> TextKeys.ANDROID_UNLOCK_LOCKED_OUT
        UnlockResult.NOT_ENROLLED -> TextKeys.ANDROID_UNLOCK_NOT_ENROLLED
        UnlockResult.HARDWARE_ERROR -> TextKeys.ANDROID_UNLOCK_HARDWARE_ERROR
    }

    fun signInWithPassword() = runBusy {
        session.signInWithPasswordInstead()
        mutableState.value = UnlockUiState()
    }

    fun acceptOffer() = runBusy {
        val enabled = session.acceptUnlockOffer()
        mutableState.value = UnlockUiState(message = UiMessage.of(TextKeys.ANDROID_UNLOCK_SETUP_FAILED).takeUnless { enabled })
    }

    fun declineOffer() {
        mutableState.value = UnlockUiState()
        session.declineUnlockOffer()
    }

    private fun runBusy(action: suspend () -> Unit) {
        if (state.value.busy) {
            return
        }
        mutableState.value = state.value.copy(busy = true)
        viewModelScope.launch { action() }
    }
}
