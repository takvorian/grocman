package de.tiktak.grocman.feature.password

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.tiktak.grocman.core.i18n.generated.TextKeys
import de.tiktak.grocman.core.network.ApiError
import de.tiktak.grocman.core.network.ApiResult
import de.tiktak.grocman.core.session.SessionManager
import de.tiktak.grocman.core.ui.UiMessage
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class PasswordChangeUiState(
    val current: String = "",
    val new: String = "",
    val repeat: String = "",
    val currentError: UiMessage? = null,
    val newError: UiMessage? = null,
    val repeatError: UiMessage? = null,
    val error: UiMessage? = null,
    val busy: Boolean = false,
) {
    val hasFieldErrors: Boolean get() = currentError != null || newError != null || repeatError != null
}

/**
 * The forced password change after sign-in (W01.3 for the app): `PUT /me/password` works with the token while the
 * change is pending. Field errors come from the server in the chosen language (`Accept-Language`).
 */
@HiltViewModel
class PasswordChangeViewModel @Inject constructor(private val session: SessionManager) : ViewModel() {

    private val mutableState = MutableStateFlow(PasswordChangeUiState())
    val state: StateFlow<PasswordChangeUiState> = mutableState.asStateFlow()

    fun onCurrentChange(value: String) = mutableState.update { it.copy(current = value, currentError = null, error = null) }

    fun onNewChange(value: String) = mutableState.update { it.copy(new = value, newError = null, error = null) }

    fun onRepeatChange(value: String) = mutableState.update { it.copy(repeat = value, repeatError = null, error = null) }

    fun submit() {
        val current = state.value
        if (current.busy) {
            return
        }
        val checked = validate(current)
        if (checked.hasFieldErrors) {
            mutableState.value = checked
            return
        }
        mutableState.value = checked.copy(busy = true, error = null)
        viewModelScope.launch {
            val result = session.changePassword(current.current, current.new)
            mutableState.value = when (result) {
                is ApiResult.Success -> PasswordChangeUiState()
                is ApiResult.Failure -> withErrors(state.value.copy(busy = false), result.error)
            }
        }
    }

    fun signOut() {
        viewModelScope.launch { session.signOut() }
    }

    private fun validate(state: PasswordChangeUiState): PasswordChangeUiState {
        val required = UiMessage.of(TextKeys.ANDROID_LOGIN_ERROR_REQUIRED)
        return state.copy(
            currentError = required.takeIf { state.current.isEmpty() },
            newError = required.takeIf { state.new.isEmpty() },
            repeatError = when {
                state.repeat.isEmpty() -> required
                state.repeat != state.new -> UiMessage.of(TextKeys.ANDROID_PASSWORD_MISMATCH)
                else -> null
            },
        )
    }

    private fun withErrors(state: PasswordChangeUiState, error: ApiError): PasswordChangeUiState = when (error) {
        ApiError.NoConnection -> state.copy(error = UiMessage.of(TextKeys.ANDROID_COMMON_NO_CONNECTION))
        is ApiError.InvalidResponse -> state.copy(error = UiMessage.of(TextKeys.ANDROID_COMMON_UNEXPECTED, error.status.toString()))
        is ApiError.Problem -> {
            val byField = error.fieldErrors.associate { it.field to UiMessage.server(it.message) }
            val other = error.detail?.let(UiMessage::server)
                ?: UiMessage.of(TextKeys.ANDROID_COMMON_UNEXPECTED, error.status.toString())
            state.copy(
                currentError = byField[CURRENT_FIELD],
                newError = byField[NEW_FIELD],
                error = other.takeIf { CURRENT_FIELD !in byField && NEW_FIELD !in byField },
            )
        }
    }

    private companion object {
        /** Field names of `PasswordChangeRequest`. */
        const val CURRENT_FIELD = "currentPassword"
        const val NEW_FIELD = "newPassword"
    }
}
