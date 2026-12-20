package de.tiktak.grocman.core.session

import de.tiktak.grocman.core.device.AppVisibility
import de.tiktak.grocman.core.device.DeviceInfo
import de.tiktak.grocman.core.device.DeviceNames
import de.tiktak.grocman.core.device.Visibility
import de.tiktak.grocman.core.i18n.TextKey
import de.tiktak.grocman.core.i18n.TextRepository
import de.tiktak.grocman.core.i18n.generated.TextKeys
import de.tiktak.grocman.core.network.ApiError
import de.tiktak.grocman.core.network.ApiResult
import de.tiktak.grocman.core.network.BearerTokenSource
import de.tiktak.grocman.core.network.ServerAddress
import de.tiktak.grocman.core.network.SessionEvent
import de.tiktak.grocman.core.network.SessionEvents
import de.tiktak.grocman.core.security.AppLock
import de.tiktak.grocman.core.security.DeviceAuthenticator
import de.tiktak.grocman.core.security.KeyProtection
import de.tiktak.grocman.core.security.OpenResult
import de.tiktak.grocman.core.security.SealResult
import de.tiktak.grocman.core.security.TokenVault
import de.tiktak.grocman.core.security.UnlockAvailability
import de.tiktak.grocman.core.security.UnlockProblem
import de.tiktak.grocman.core.security.UnlockPromptTexts
import de.tiktak.grocman.core.storage.DeviceSettings
import de.tiktak.grocman.core.storage.DeviceSettingsRepository
import de.tiktak.grocman.core.storage.OrphanedToken
import de.tiktak.grocman.core.storage.SessionStore
import de.tiktak.grocman.core.storage.StoredSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Outcome of an unlock attempt. */
enum class UnlockResult {
    UNLOCKED,
    CANCELLED,
    SIGNED_OUT,

    /** H3: the dialog failed for a reason of its own ([UnlockProblem]); the app stays locked. */
    LOCKED_OUT_TEMPORARILY,
    LOCKED_OUT,
    NOT_ENROLLED,
    HARDWARE_ERROR,
    ;

    companion object {
        fun of(problem: UnlockProblem): UnlockResult = when (problem) {
            UnlockProblem.TRY_AGAIN -> CANCELLED
            UnlockProblem.LOCKED_OUT_TEMPORARILY -> LOCKED_OUT_TEMPORARILY
            UnlockProblem.LOCKED_OUT -> LOCKED_OUT
            UnlockProblem.NOT_ENROLLED -> NOT_ENROLLED
            UnlockProblem.HARDWARE_ERROR -> HARDWARE_ERROR
        }
    }
}

/**
 * The session of the app (A01.1, A01.2, A00.11, Q-SEC-3, Q-SEC-11): sign-in with a device token, the token encrypted
 * on the device, unlocking, re-locking after the background time, forced password change, sign-out. The decrypted
 * token exists only in memory and only while the app is unlocked.
 */
class SessionManager(
    private val settings: DeviceSettingsRepository,
    private val store: SessionStore,
    private val vault: TokenVault,
    private val authenticator: DeviceAuthenticator,
    private val signInService: SignInService,
    private val account: AccountService,
    private val texts: TextRepository,
    private val appLock: AppLock,
    private val device: DeviceInfo,
    private val endListeners: Set<SessionEndListener>,
    events: SessionEvents,
    visibility: AppVisibility,
    private val scope: CoroutineScope,
) : BearerTokenSource {

    private val mutableState = MutableStateFlow<SessionState>(SessionState.Starting)
    val state: StateFlow<SessionState> = mutableState.asStateFlow()

    @Volatile
    private var token: String? = null

    @Volatile
    private var lockSettings = DeviceSettings()

    private var lockTimer: Job? = null

    /** H2: the keystore could not seal the token at sign-in; the session lasts only while the app runs. */
    @Volatile
    private var unstored: UnstoredToken? = null

    private val tokenNotStored: Boolean get() = unstored != null

    init {
        scope.launch { events.flow.collect(::onSessionEvent) }
        // H4: the lock settings are kept in memory, so that the return decides the lock without reading the store.
        scope.launch { settings.settings.collect { lockSettings = it } }
        scope.launch { visibility.changes().collect(::onVisibilityChange) }
    }

    override fun bearerToken(): String? = token

    /** Reads the stored session at app start: signed out, locked, or (unlocking off) signed in. Runs once. */
    suspend fun start() {
        if (state.value != SessionState.Starting) {
            return
        }
        val stored = store.load()
        when {
            stored == null -> mutableState.value = SessionState.SignedOut()
            stored.token.protection == KeyProtection.USER_AUTHENTICATION -> mutableState.value = SessionState.Locked
            else -> resume(stored, vault.openWithoutDialog(stored.token))
        }
    }

    suspend fun signIn(address: ServerAddress, username: String, password: String): SignInResult {
        val deviceName = DeviceNames.of(device)
        val result = signInService.signIn(address, username, password, deviceName)
        if (result is SignInResult.Success) {
            establish(address, result, deviceName)
        }
        return result
    }

    /** `PUT /me/password` while the change is pending; afterwards the session continues (W01.3). */
    suspend fun changePassword(current: String, new: String): ApiResult<Unit> {
        val address = serverAddress() ?: return ApiResult.Failure(ApiError.NoConnection)
        val result = account.changePassword(address, current, new)
        if (result is ApiResult.Success) {
            when (val me = account.me(address)) {
                is ApiResult.Success -> enterFullAccess(me.value, offerUnlock = true)
                is ApiResult.Failure -> return me
            }
        }
        return result
    }

    /** Opens the token with the system dialog (A00.11). */
    suspend fun unlock(): UnlockResult {
        val stored = store.load() ?: return signedOut(SignOutNotice.SessionEnded)
        return when (val opened = appLock.whilePrompting { vault.open(stored.token, promptTexts()) }) {
            OpenResult.Cancelled -> UnlockResult.CANCELLED
            is OpenResult.Refused -> UnlockResult.of(opened.problem)
            else -> {
                resume(stored, opened)
                if (token != null) UnlockResult.UNLOCKED else UnlockResult.SIGNED_OUT
            }
        }
    }

    /** From the lock screen: forget the locked token and sign in with the password again. */
    suspend fun signInWithPasswordInstead() {
        val stored = store.load()
        forget(orphan = stored?.let { orphanOf(it.tokenId, it.user) }, notice = null, end = SessionEnd.TOKEN_LOST)
    }

    /** Accepts the offer after the first sign-in: protect the token with the unlock key (A00.11). */
    suspend fun acceptUnlockOffer(): Boolean {
        val user = (state.value as? SessionState.UnlockOffer)?.user ?: return false
        val enabled = setUnlockEnabled(true)
        if (enabled) {
            mutableState.value = SessionState.SignedIn(user)
        }
        return enabled
    }

    fun declineUnlockOffer() {
        val user = (state.value as? SessionState.UnlockOffer)?.user ?: return
        mutableState.value = signedIn(user)
    }

    /** Whether the device can offer unlocking with a biometric at all (A00.11: otherwise the offer is not shown). */
    fun isUnlockAvailable(): Boolean = authenticator.availability() == UnlockAvailability.AVAILABLE

    /** Switches unlocking on or off (A01.6); switching on asks for the biometric once. */
    suspend fun setUnlockEnabled(enabled: Boolean): Boolean {
        val current = token ?: return false
        if (tokenNotStored) {
            return false
        }
        val sealed = if (enabled) {
            (appLock.whilePrompting { vault.sealWithUnlockKey(current, promptTexts(TextKeys.ANDROID_UNLOCK_SETUP_TITLE)) } as? SealResult.Sealed)?.token
                ?: return false
        } else {
            (vault.sealWithDeviceKey(current) as? SealResult.Sealed)?.token ?: return false
        }
        store.saveToken(sealed)
        settings.setUnlockEnabled(enabled)
        vault.deleteKey(if (enabled) KeyProtection.DEVICE else KeyProtection.USER_AUTHENTICATION)
        return true
    }

    /**
     * Chooses the language (A00.5): at once on the device, and at the user when signed in (`PATCH /me`). Returns
     * whether the language could be saved at the user; `true` when there is no user to save it at.
     */
    suspend fun chooseLanguage(language: String): Boolean {
        texts.choose(language)
        val user = (state.value as? SessionState.SignedIn)?.user ?: return true
        val address = serverAddress() ?: return false
        refreshTexts(address)
        return saveLanguage(address, user, language)
    }

    /** Signs out: revokes the device's own token on the server, then forgets it in any case. */
    suspend fun signOut(): SignOutNotice {
        val session = store.load()
        val known = session?.let { UnstoredToken(it.tokenId, it.tokenName) } ?: unstored
        val user = session?.user ?: currentUser()
        val address = serverAddress()
        // Without the token in memory (locked) the server would answer 401 to any request: that proves nothing.
        val revoked = known != null && address != null && token != null &&
            isRevoked(account.revokeToken(address, known.id))
        val notice = when {
            known == null || revoked -> SignOutNotice.SignedOut
            token == null -> SignOutNotice.SignedOutLocked(known.name)
            else -> SignOutNotice.SignedOutOffline(known.name)
        }
        // H6: a token that could not be revoked is revoked when this user signs in on this server again; a revoked
        // one needs no entry any more (H2: an unstored token was remembered at sign-in).
        val own = known?.let { orphanOf(it.id, user) }
        if (revoked && own != null) {
            store.forgetOrphanedTokens(setOf(own))
        }
        val orphan = own.takeUnless { revoked }
        forget(orphan = orphan, notice = notice, end = SessionEnd.SIGNED_OUT)
        return notice
    }

    /**
     * A00.11 / H4: the plain token leaves memory in the background: at once with the delay "immediately", otherwise
     * when the delay has passed (timer on the app scope). The check on return is the safety net for a timer that did
     * not run (deep sleep, process frozen).
     */
    private fun onVisibilityChange(visibility: Visibility) {
        lockTimer?.cancel()
        val current = lockSettings
        if (visibility == Visibility.BACKGROUND) {
            appLock.onBackground(tokenInMemory = token != null)
            lockIf(appLock.isLockDue(current.unlockEnabled, current.lockDelay))
            if (current.unlockEnabled && token != null) {
                lockTimer = scope.launch {
                    appLock.awaitDelay(current.lockDelay)
                    lockIf(appLock.isLockDue(current.unlockEnabled, current.lockDelay))
                }
            }
            return
        }
        lockIf(appLock.shouldLockOnReturn(current.unlockEnabled, current.lockDelay))
    }

    private fun lockIf(due: Boolean) {
        if (due && token != null) {
            token = null
            mutableState.value = SessionState.Locked
        }
    }

    /** Hook for screens that must not re-lock while shown (cooking, shopping list; A00.11). */
    fun keepUnlocked(): AppLock.KeepUnlocked = appLock.keepUnlocked()

    /** Reads the user again (permissions, pending password change); without connection the stored user stays. */
    suspend fun refreshUser() {
        val address = serverAddress() ?: return
        val me = account.me(address)
        if (me is ApiResult.Success && token != null) {
            store.saveUser(me.value)
            mutableState.value = stateFor(me.value)
        }
    }

    private suspend fun establish(address: ServerAddress, result: SignInResult.Success, deviceName: String) {
        val response = result.response
        val user = UserProfile.of(response.user)
        settings.setServerAddress(address)
        settings.setUnlockEnabled(false)
        val sealed = vault.sealWithDeviceKey(response.token)
        token = response.token
        revokeOrphanedTokens(address, user)
        unstored = if (sealed is SealResult.Sealed) {
            store.save(StoredSession(sealed.token, response.accessToken.id, deviceName, user))
            null
        } else {
            // H2 / H6: lost with the process unless revoked; the next sign-in of this user revokes it.
            store.rememberOrphanedToken(OrphanedToken(address.value, user.id, response.accessToken.id))
            UnstoredToken(response.accessToken.id, deviceName)
        }
        if (user.mustChangePassword) {
            mutableState.value = SessionState.PasswordChangeRequired(user)
        } else {
            enterFullAccess(user, offerUnlock = true)
        }
    }

    private suspend fun enterFullAccess(user: UserProfile, offerUnlock: Boolean) {
        store.saveUser(user)
        val address = serverAddress()
        val chosen = texts.language.value
        val synced = if (address != null && user.language != chosen) {
            (account.updateLanguage(address, user, chosen) as? ApiResult.Success)?.value ?: user
        } else {
            user
        }
        store.saveUser(synced)
        address?.let(::refreshTexts)
        mutableState.value = if (offerUnlock && !tokenNotStored && isUnlockAvailable() && !settings.current().unlockEnabled) {
            SessionState.UnlockOffer(synced)
        } else {
            signedIn(synced)
        }
    }

    private suspend fun resume(stored: StoredSession, opened: OpenResult) {
        when (opened) {
            is OpenResult.Opened -> {
                token = opened.token
                // Q-I18N-3: texts loaded while locked could only be the anonymous ones; reload signed in (ETag).
                serverAddress()?.let(::refreshTexts)
                val user = stored.user
                if (user != null) {
                    // Shown at once, also offline; permissions and pending password change are refreshed meanwhile.
                    mutableState.value = stateFor(user)
                    scope.launch { refreshUser() }
                } else {
                    refreshUser()
                }
                if (token != null && (state.value == SessionState.Starting || state.value == SessionState.Locked)) {
                    forget(orphan = orphanOf(stored.tokenId, stored.user), notice = SignOutNotice.SessionEnded, end = SessionEnd.TOKEN_LOST)
                }
            }
            OpenResult.KeyInvalidated ->
                forget(orphan = orphanOf(stored.tokenId, stored.user), notice = SignOutNotice.KeyInvalidated, end = SessionEnd.TOKEN_LOST)
            OpenResult.UsePassword ->
                forget(orphan = orphanOf(stored.tokenId, stored.user), notice = null, end = SessionEnd.TOKEN_LOST)
            OpenResult.Cancelled, is OpenResult.Refused -> mutableState.value = SessionState.Locked
        }
    }

    private fun stateFor(user: UserProfile): SessionState =
        if (user.mustChangePassword) SessionState.PasswordChangeRequired(user) else signedIn(user)

    private fun signedIn(user: UserProfile) =
        SessionState.SignedIn(user, if (tokenNotStored) SessionNotice.TOKEN_NOT_STORED else null)

    private suspend fun onSessionEvent(event: SessionEvent) {
        if (token == null) {
            return
        }
        when (event) {
            SessionEvent.TOKEN_REJECTED ->
                forget(orphan = null, notice = SignOutNotice.SessionEnded, end = SessionEnd.TOKEN_LOST)
            SessionEvent.PASSWORD_CHANGE_REQUIRED -> currentUser()?.let {
                mutableState.value = SessionState.PasswordChangeRequired(it.copy(mustChangePassword = true))
            }
        }
    }

    private suspend fun forget(orphan: OrphanedToken?, notice: SignOutNotice?, end: SessionEnd) {
        token = null
        unstored = null
        store.clear(orphan)
        texts.forgetSignedInTexts()
        vault.deleteKeys()
        settings.setUnlockEnabled(false)
        endListeners.forEach { it.onSessionEnded(end) }
        mutableState.value = SessionState.SignedOut(notice)
    }

    private suspend fun signedOut(notice: SignOutNotice): UnlockResult {
        forget(orphan = null, notice = notice, end = SessionEnd.TOKEN_LOST)
        return UnlockResult.SIGNED_OUT
    }

    /**
     * Tokens that could not be revoked are revoked by the next session of the same user on the same server (H6, best
     * effort); entries of other users or servers stay untouched.
     */
    private suspend fun revokeOrphanedTokens(address: ServerAddress, user: UserProfile) {
        val mine = store.orphanedTokens().filter { it.server == address.value && it.userId == user.id }
        val done = mine.filter { isRevoked(account.revokeToken(address, it.tokenId)) }.toSet()
        store.forgetOrphanedTokens(done)
    }

    private suspend fun orphanOf(tokenId: Long, user: UserProfile?): OrphanedToken? {
        val address = serverAddress() ?: return null
        return user?.let { OrphanedToken(address.value, it.id, tokenId) }
    }

    private suspend fun saveLanguage(address: ServerAddress, user: UserProfile, language: String): Boolean {
        val updated = account.updateLanguage(address, user, language)
        if (updated is ApiResult.Success) {
            store.saveUser(updated.value)
            mutableState.value = signedIn(updated.value)
        }
        return updated is ApiResult.Success
    }

    private fun refreshTexts(address: ServerAddress) {
        scope.launch { texts.refresh(address, signedIn = token != null) }
    }

    private fun currentUser(): UserProfile? = when (val current = state.value) {
        is SessionState.SignedIn -> current.user
        is SessionState.UnlockOffer -> current.user
        is SessionState.PasswordChangeRequired -> current.user
        else -> null
    }

    private suspend fun serverAddress(): ServerAddress? = settings.current().serverAddress

    private fun promptTexts(title: TextKey = TextKeys.ANDROID_UNLOCK_PROMPT_TITLE): UnlockPromptTexts {
        val current = texts.texts.value
        val subtitle = if (authenticator.allowsDeviceCredential) {
            TextKeys.ANDROID_UNLOCK_PROMPT_SUBTITLE
        } else {
            TextKeys.ANDROID_UNLOCK_PROMPT_SUBTITLE_BIOMETRIC_ONLY
        }
        return UnlockPromptTexts(current[title], current[subtitle], current[TextKeys.ANDROID_UNLOCK_PROMPT_USE_PASSWORD])
    }

    /** Revoked, or already unknown to the server (404) or rejected (401): the token is gone either way. */
    private fun isRevoked(result: ApiResult<Unit>): Boolean = when (result) {
        is ApiResult.Success -> true
        is ApiResult.Failure -> (result.error as? ApiError.Problem)?.status in GONE_STATUSES
    }

    private companion object {
        val GONE_STATUSES = setOf(401, 404)
    }
}

/** The id and name of a token that is known only in memory (H2). */
private data class UnstoredToken(val id: Long, val name: String)
