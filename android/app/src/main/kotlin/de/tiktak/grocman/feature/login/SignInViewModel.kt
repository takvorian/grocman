package de.tiktak.grocman.feature.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.tiktak.grocman.core.i18n.Language
import de.tiktak.grocman.core.i18n.TextRepository
import de.tiktak.grocman.core.i18n.generated.TextKeys
import de.tiktak.grocman.core.network.ApiErrorMessages
import de.tiktak.grocman.core.network.ServerAddress
import de.tiktak.grocman.core.session.SessionManager
import de.tiktak.grocman.core.session.SessionState
import de.tiktak.grocman.core.session.SignInResult
import de.tiktak.grocman.core.session.SignOutNotice
import de.tiktak.grocman.core.storage.DeviceSettingsRepository
import de.tiktak.grocman.core.ui.UiMessage
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the sign-in screen shows (A01.1). */
data class SignInUiState(
    val address: String = "",
    val username: String = "",
    val password: String = "",
    val languages: List<Language> = emptyList(),
    val addressError: UiMessage? = null,
    val usernameError: UiMessage? = null,
    val passwordError: UiMessage? = null,
    val error: UiMessage? = null,
    val notice: UiMessage? = null,
    val busy: Boolean = false,
) {
    /** The note for addresses without https (A01.1: cleartext is allowed for home networks). */
    val showInsecureNote: Boolean get() = ServerAddress.parse(address)?.isSecure == false
}

/**
 * The first sign-in (A01.1, D5): server address, user name, password, language. Wrong input and lock-out are reported
 * without saying which part was wrong (W01.2); the password is held only until the request is sent.
 */
@HiltViewModel
class SignInViewModel @Inject constructor(
    private val session: SessionManager,
    private val texts: TextRepository,
    private val settings: DeviceSettingsRepository,
) : ViewModel() {

    private val mutableState = MutableStateFlow(SignInUiState())
    val state: StateFlow<SignInUiState> = mutableState.asStateFlow()

    private var languageLookup: Job? = null

    init {
        viewModelScope.launch { initialise() }
        viewModelScope.launch {
            // The view model outlives the session, a typed password does not: any session that begins or ends clears it.
            session.state.collect { current ->
                when (current) {
                    SessionState.Starting -> Unit
                    is SessionState.SignedOut ->
                        mutableState.update { it.copy(password = "", busy = false, notice = current.notice?.let(::noticeMessage)) }
                    else -> mutableState.update { it.copy(password = "") }
                }
            }
        }
    }

    fun onAddressChange(value: String) {
        mutableState.update { it.copy(address = value, addressError = null, error = null) }
        languageLookup?.cancel()
        languageLookup = viewModelScope.launch {
            delay(LANGUAGE_LOOKUP_DELAY_MILLIS)
            loadLanguages(ServerAddress.parse(value))
        }
    }

    fun onUsernameChange(value: String) = mutableState.update { it.copy(username = value, usernameError = null, error = null) }

    fun onPasswordChange(value: String) = mutableState.update { it.copy(password = value, passwordError = null, error = null) }

    /**
     * The language applies at once (A00.5), before sign-in only on the device; a language that only the server has
     * gets its sign-in texts from there.
     */
    fun onLanguageChange(language: String) {
        viewModelScope.launch {
            session.chooseLanguage(language)
            ServerAddress.parse(state.value.address)?.let { texts.refresh(it, signedIn = false) }
        }
    }

    fun submit() {
        val current = state.value
        val address = ServerAddress.parse(current.address)
        val invalid = validate(current, address)
        if (invalid != null || address == null || current.busy) {
            mutableState.value = invalid ?: current
            return
        }
        mutableState.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            val result = session.signIn(address, current.username.trim(), current.password)
            mutableState.update {
                it.copy(busy = false, password = if (result is SignInResult.Success) "" else it.password, error = messageFor(result, address))
            }
        }
    }

    private suspend fun initialise() {
        val stored = settings.current().serverAddress
        mutableState.update { it.copy(address = stored?.value.orEmpty()) }
        loadLanguages(stored)
    }

    private suspend fun loadLanguages(address: ServerAddress?) {
        val languages = texts.selectableLanguages(address)
        mutableState.update { it.copy(languages = languages) }
    }

    private fun validate(current: SignInUiState, address: ServerAddress?): SignInUiState? {
        val addressError = when {
            current.address.isBlank() -> UiMessage.of(TextKeys.ANDROID_LOGIN_ERROR_REQUIRED)
            address == null -> UiMessage.of(TextKeys.ANDROID_LOGIN_ERROR_ADDRESS_INVALID)
            else -> null
        }
        val usernameError = UiMessage.of(TextKeys.ANDROID_LOGIN_ERROR_REQUIRED).takeIf { current.username.isBlank() }
        val passwordError = UiMessage.of(TextKeys.ANDROID_LOGIN_ERROR_REQUIRED).takeIf { current.password.isEmpty() }
        if (addressError == null && usernameError == null && passwordError == null) {
            return null
        }
        return current.copy(addressError = addressError, usernameError = usernameError, passwordError = passwordError)
    }

    private fun messageFor(result: SignInResult, address: ServerAddress): UiMessage? = when (result) {
        is SignInResult.Success, SignInResult.AlreadySignedIn -> null
        SignInResult.InvalidCredentials -> UiMessage.of(TextKeys.ANDROID_LOGIN_ERROR_INVALID_CREDENTIALS)
        is SignInResult.LockedOut -> UiMessage.of(
            TextKeys.ANDROID_LOGIN_ERROR_LOCKED,
            texts.texts.value.formats.number(LockoutMinutes.of(result.retryAfterSeconds)),
        )
        SignInResult.Unreachable -> UiMessage.of(TextKeys.ANDROID_LOGIN_ERROR_UNREACHABLE, address.display)
        SignInResult.NotGrocman -> UiMessage.of(TextKeys.ANDROID_LOGIN_ERROR_NOT_GROCMAN, address.display)
        is SignInResult.Failed -> ApiErrorMessages.general(result.error, unexpected = TextKeys.ANDROID_LOGIN_ERROR_UNEXPECTED)
    }

    private fun noticeMessage(notice: SignOutNotice): UiMessage = when (notice) {
        SignOutNotice.SignedOut -> UiMessage.of(TextKeys.ANDROID_LOGIN_SIGNED_OUT)
        is SignOutNotice.SignedOutOffline -> UiMessage.of(TextKeys.ANDROID_LOGIN_SIGNED_OUT_OFFLINE, notice.tokenName)
        is SignOutNotice.SignedOutLocked -> UiMessage.of(TextKeys.ANDROID_LOGIN_SIGNED_OUT_LOCKED, notice.tokenName)
        SignOutNotice.SessionEnded -> UiMessage.of(TextKeys.ANDROID_LOGIN_SESSION_ENDED)
        SignOutNotice.KeyInvalidated -> UiMessage.of(TextKeys.ANDROID_LOGIN_KEY_INVALIDATED)
    }

    private companion object {
        /** Wait for a pause in typing before asking the server for its languages. */
        const val LANGUAGE_LOOKUP_DELAY_MILLIS = 600L
    }
}

/** The waiting time of a lock-out in whole minutes, rounded up, at least one (Q-SEC-4: five minutes). */
object LockoutMinutes {
    private const val SECONDS_PER_MINUTE = 60
    private const val DEFAULT_MINUTES = 5L

    fun of(retryAfterSeconds: Long?): Long {
        val seconds = retryAfterSeconds ?: return DEFAULT_MINUTES
        return maxOf(1, (seconds + SECONDS_PER_MINUTE - 1) / SECONDS_PER_MINUTE)
    }
}
