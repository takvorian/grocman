package de.tiktak.grocman.core.session

import de.tiktak.grocman.core.device.AppVisibility
import de.tiktak.grocman.core.device.DeviceInfo
import de.tiktak.grocman.core.device.DeviceNames
import de.tiktak.grocman.core.device.Visibility
import de.tiktak.grocman.core.i18n.TextKey
import de.tiktak.grocman.core.i18n.TextRepository
import de.tiktak.grocman.core.i18n.generated.TextKeys
import de.tiktak.grocman.core.network.ApiCaller
import de.tiktak.grocman.core.network.ApiError
import de.tiktak.grocman.core.network.ApiResult
import de.tiktak.grocman.core.network.BearerTokenSource
import de.tiktak.grocman.core.network.ServerAddress
import de.tiktak.grocman.core.network.SessionEvent
import de.tiktak.grocman.core.network.SessionEvents
import de.tiktak.grocman.core.network.SessionReport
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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
 *
 * Every action here suspends (store, server, unlock dialog), and meanwhile the app can lock, the session can end and
 * another user can sign in. An action therefore belongs to the [OpenSession] (or, where locking must not stop it, to
 * the [DeviceSession]) it started in: signed-in states are shown only through [show], sessions end only through
 * [endSession], and changes of the stored session carry the same condition into the store's transaction. What arrives
 * for a session no longer in force is dropped. States and sessions change on the main thread only, so nothing comes
 * between a check and the change right after it.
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

    // Both are written on the main thread only, but also read by the store's and the HTTP client's threads.
    /** The session of this device, locked or not; `null` when signed out. */
    @Volatile
    private var session: DeviceSession? = null

    /** The unlocked session with its token; `null` while locked or signed out. */
    @Volatile
    private var open: OpenSession? = null

    @Volatile
    private var lockSettings = DeviceSettings()

    private var lockTimer: Job? = null

    init {
        scope.launch { events.flow.collect(::onSessionReport) }
        // H4: the lock settings are kept in memory, so that the return decides the lock without reading the store.
        scope.launch { settings.settings.collect { lockSettings = it } }
        scope.launch { visibility.changes().collect(::onVisibilityChange) }
    }

    override fun bearerToken(): String? = open?.token

    /** Reads the stored session at app start: signed out, locked, or (unlocking off) signed in. Runs once. */
    suspend fun start() {
        if (state.value != SessionState.Starting) {
            return
        }
        val stored = store.load()
        if (stored == null) {
            mutableState.value = SessionState.SignedOut()
            return
        }
        val found = newSession(unstored = null).also { session = it }
        if (stored.token.protection == KeyProtection.USER_AUTHENTICATION) {
            mutableState.value = SessionState.Locked
        } else {
            resume(found, stored, vault.openWithoutDialog(stored.token))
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
        val changing = open
        val address = serverAddress()
        if (changing == null || address == null) {
            return ApiResult.Failure(ApiError.NoConnection)
        }
        val result = account.changePassword(address, current, new)
        if (result is ApiResult.Success) {
            when (val me = account.me(address)) {
                is ApiResult.Success -> enterFullAccess(changing, me.value, offerUnlock = true)
                is ApiResult.Failure -> return me
            }
        }
        return result
    }

    /** Opens the token with the system dialog (A00.11). */
    suspend fun unlock(): UnlockResult {
        val locked = session
        val stored = store.load()
        if (locked == null || stored == null) {
            endSession(locked, orphan = null, notice = SignOutNotice.SessionEnded, end = SessionEnd.TOKEN_LOST)
            return UnlockResult.SIGNED_OUT
        }
        return when (val opened = appLock.whilePrompting { vault.open(stored.token, promptTexts()) }) {
            OpenResult.Cancelled -> UnlockResult.CANCELLED
            is OpenResult.Refused -> UnlockResult.of(opened.problem)
            else -> {
                resume(locked, stored, opened)
                // Unlocked also when the app has locked again meanwhile: the dialog did not fail.
                if (session === locked) UnlockResult.UNLOCKED else UnlockResult.SIGNED_OUT
            }
        }
    }

    /** From the lock screen: forget the locked token and sign in with the password again. */
    suspend fun signInWithPasswordInstead() {
        val locked = session
        val stored = store.load()
        endSession(locked, orphan = stored?.let { orphanOf(it.tokenId, it.user) }, notice = null, end = SessionEnd.TOKEN_LOST)
    }

    /** Accepts the offer after the first sign-in: protect the token with the unlock key (A00.11). */
    suspend fun acceptUnlockOffer(): Boolean {
        val offered = open ?: return false
        val user = (state.value as? SessionState.UnlockOffer)?.user ?: return false
        val enabled = setUnlockEnabled(true)
        if (enabled) {
            show(offered, signedIn(offered, user))
        }
        return enabled
    }

    fun declineUnlockOffer() {
        val offered = open ?: return
        val user = (state.value as? SessionState.UnlockOffer)?.user ?: return
        show(offered, signedIn(offered, user))
    }

    /** Whether the device can offer unlocking with a biometric at all (A00.11: otherwise the offer is not shown). */
    fun isUnlockAvailable(): Boolean = authenticator.availability() == UnlockAvailability.AVAILABLE

    /**
     * Switches unlocking on or off (A01.6); switching on asks for the biometric once. Nothing changes if the app locks
     * or the session ends before the newly sealed token is stored; from then on only the end of the session stops it,
     * so that locking never leaves token, setting and key in disagreement.
     */
    suspend fun setUnlockEnabled(enabled: Boolean): Boolean {
        val current = open ?: return false
        if (current.session.unstored != null) {
            return false
        }
        val sealed = if (enabled) {
            (appLock.whilePrompting { vault.sealWithUnlockKey(current.token, promptTexts(TextKeys.ANDROID_UNLOCK_SETUP_TITLE)) } as? SealResult.Sealed)?.token
                ?: return false
        } else {
            (vault.sealWithDeviceKey(current.token) as? SealResult.Sealed)?.token ?: return false
        }
        val switched = store.saveToken(sealed) { open === current } &&
            settings.setUnlockEnabled(enabled) { session === current.session } &&
            session === current.session
        if (!switched) {
            return false
        }
        vault.deleteKey(if (enabled) KeyProtection.DEVICE else KeyProtection.USER_AUTHENTICATION)
        return true
    }

    /**
     * Chooses the language (A00.5): at once on the device, and at the user when signed in (`PATCH /me`). Returns
     * whether the language could be saved at the user; `true` when there is no user to save it at.
     */
    suspend fun chooseLanguage(language: String): Boolean {
        texts.choose(language)
        val current = open ?: return true
        val user = (state.value as? SessionState.SignedIn)?.user ?: return true
        val address = serverAddress() ?: return false
        refreshTexts(current, address)
        return saveLanguage(current, address, user, language)
    }

    /** Signs out: revokes the device's own token on the server, then forgets it in any case. */
    suspend fun signOut(): SignOutNotice {
        val leaving = session
        val stored = store.load()
        val known = stored?.let { UnstoredToken(it.tokenId, it.tokenName) } ?: leaving?.unstored
        val user = stored?.user ?: currentUser()
        val address = serverAddress()
        // Without the token in memory (locked) the server would answer 401 to any request: that proves nothing.
        val unlocked = open
        val revoked = known != null && address != null && unlocked != null &&
            isRevoked(unlocked, account.revokeToken(address, known.id))
        val notice = when {
            known == null || revoked -> SignOutNotice.SignedOut
            unlocked == null -> SignOutNotice.SignedOutLocked(known.name)
            else -> SignOutNotice.SignedOutOffline(known.name)
        }
        // H6: a token that could not be revoked is revoked when this user signs in on this server again; a revoked
        // one needs no entry any more (H2: an unstored token was remembered at sign-in).
        val own = known?.let { orphanOf(it.id, user) }
        if (revoked && own != null) {
            store.forgetOrphanedTokens(setOf(own))
        }
        val orphan = own.takeUnless { revoked }
        endSession(leaving, orphan = orphan, notice = notice, end = SessionEnd.SIGNED_OUT)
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
            appLock.onBackground(tokenInMemory = open != null)
            lockIf(appLock.isLockDue(current.unlockEnabled, current.lockDelay))
            if (current.unlockEnabled && open != null) {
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
        if (due && open != null) {
            open = null
            mutableState.value = SessionState.Locked
        }
    }

    /** Hook for screens that must not re-lock while shown (cooking, shopping list; A00.11). */
    fun keepUnlocked(): AppLock.KeepUnlocked = appLock.keepUnlocked()

    /** Reads the user again (permissions, pending password change); without connection the stored user stays. */
    suspend fun refreshUser() {
        open?.let { refreshUser(it) }
    }

    private suspend fun refreshUser(current: OpenSession) {
        val address = serverAddress() ?: return
        val me = account.me(address)
        if (me is ApiResult.Success && store.saveUser(me.value) { open === current }) {
            show(current, stateFor(current, me.value))
        }
    }

    private suspend fun establish(address: ServerAddress, result: SignInResult.Success, deviceName: String) {
        val response = result.response
        val user = UserProfile.of(response.user)
        settings.setServerAddress(address)
        settings.setUnlockEnabled(false)
        val sealed = vault.sealWithDeviceKey(response.token)
        val unstored = UnstoredToken(response.accessToken.id, deviceName).takeUnless { sealed is SealResult.Sealed }
        val signedIn = OpenSession(newSession(unstored), response.token)
        session = signedIn.session
        open = signedIn
        revokeOrphanedTokens(signedIn, address, user)
        if (sealed is SealResult.Sealed) {
            store.save(StoredSession(sealed.token, response.accessToken.id, deviceName, user)) { session === signedIn.session }
        } else {
            // H2 / H6: lost with the process unless revoked; the next sign-in of this user revokes it.
            store.rememberOrphanedToken(OrphanedToken(address.value, user.id, response.accessToken.id))
        }
        if (user.mustChangePassword) {
            show(signedIn, SessionState.PasswordChangeRequired(user))
        } else {
            enterFullAccess(signedIn, user, offerUnlock = true)
        }
    }

    private suspend fun enterFullAccess(current: OpenSession, user: UserProfile, offerUnlock: Boolean) {
        if (!store.saveUser(user) { open === current }) {
            return
        }
        val address = serverAddress()
        val chosen = texts.language.value
        val synced = if (address != null && user.language != chosen) {
            (account.updateLanguage(address, user, chosen) as? ApiResult.Success)?.value ?: user
        } else {
            user
        }
        if (!store.saveUser(synced) { open === current }) {
            return
        }
        address?.let { refreshTexts(current, it) }
        val offer = offerUnlock && current.session.unstored == null && isUnlockAvailable() && !settings.current().unlockEnabled
        show(current, if (offer) SessionState.UnlockOffer(synced) else signedIn(current, synced))
    }

    private suspend fun resume(found: DeviceSession, stored: StoredSession, opened: OpenResult) {
        when (opened) {
            is OpenResult.Opened -> if (session === found) {
                resumeOpened(OpenSession(found, opened.token), stored)
            }
            OpenResult.KeyInvalidated ->
                endSession(found, orphan = orphanOf(stored.tokenId, stored.user), notice = SignOutNotice.KeyInvalidated, end = SessionEnd.TOKEN_LOST)
            OpenResult.UsePassword ->
                endSession(found, orphan = orphanOf(stored.tokenId, stored.user), notice = null, end = SessionEnd.TOKEN_LOST)
            OpenResult.Cancelled, is OpenResult.Refused -> Unit
        }
    }

    private suspend fun resumeOpened(resumed: OpenSession, stored: StoredSession) {
        open = resumed
        // Q-I18N-3: texts loaded while locked could only be the anonymous ones; reload signed in (ETag).
        serverAddress()?.let { refreshTexts(resumed, it) }
        val user = stored.user
        if (user != null) {
            // Shown at once, also offline; permissions and pending password change are refreshed meanwhile.
            if (show(resumed, stateFor(resumed, user))) {
                scope.launch { refreshUser(resumed) }
            }
            return
        }
        refreshUser(resumed)
        if (open === resumed && currentUser() == null) {
            endSession(resumed.session, orphan = null, notice = SignOutNotice.SessionEnded, end = SessionEnd.TOKEN_LOST)
        }
    }

    /** Shows [next], a state of the unlocked session [current], if that session is still in force and unlocked. */
    private fun show(current: OpenSession, next: SessionState): Boolean {
        val inForce = open === current
        if (inForce) {
            mutableState.value = next
        }
        return inForce
    }

    private fun stateFor(current: OpenSession, user: UserProfile): SessionState =
        if (user.mustChangePassword) SessionState.PasswordChangeRequired(user) else signedIn(current, user)

    private fun signedIn(current: OpenSession, user: UserProfile) =
        SessionState.SignedIn(user, SessionNotice.TOKEN_NOT_STORED.takeIf { current.session.unstored != null })

    /** Only an answer to a request with the token in force says anything about this session (A01.2). */
    private suspend fun onSessionReport(report: SessionReport) {
        val current = open?.takeIf { it.token == report.token } ?: return
        when (report.event) {
            SessionEvent.TOKEN_REJECTED ->
                endSession(current.session, orphan = null, notice = SignOutNotice.SessionEnded, end = SessionEnd.TOKEN_LOST)
            SessionEvent.PASSWORD_CHANGE_REQUIRED -> currentUser()?.let {
                show(current, SessionState.PasswordChangeRequired(it.copy(mustChangePassword = true)))
            }
        }
    }

    /**
     * Ends [ending] and forgets it on the device, once: nothing happens if it has ended meanwhile. The sign-in screen
     * appears with the last step, so nobody can sign in while this runs. Once begun it runs to its end, also when the
     * screen that asked for it goes away: a half-ended session would stay on the screen without a token.
     */
    private suspend fun endSession(ending: DeviceSession?, orphan: OrphanedToken?, notice: SignOutNotice?, end: SessionEnd) {
        if (session !== ending) {
            return
        }
        session = null
        open = null
        withContext(NonCancellable) {
            ending?.textLoads?.coroutineContext?.job?.cancelAndJoin()
            store.clear(orphan)
            texts.forgetSignedInTexts()
            vault.deleteKeys()
            settings.setUnlockEnabled(false)
            endListeners.forEach { it.onSessionEnded(end) }
            mutableState.value = SessionState.SignedOut(notice)
        }
    }

    /**
     * Tokens that could not be revoked are revoked by the next session of the same user on the same server (H6, best
     * effort); entries of other users or servers stay untouched.
     */
    private suspend fun revokeOrphanedTokens(current: OpenSession, address: ServerAddress, user: UserProfile) {
        val mine = store.orphanedTokens().filter { it.server == address.value && it.userId == user.id }
        val done = mine.filter { isRevoked(current, account.revokeToken(address, it.tokenId)) }.toSet()
        store.forgetOrphanedTokens(done)
    }

    private suspend fun orphanOf(tokenId: Long, user: UserProfile?): OrphanedToken? {
        val address = serverAddress() ?: return null
        return user?.let { OrphanedToken(address.value, it.id, tokenId) }
    }

    private suspend fun saveLanguage(current: OpenSession, address: ServerAddress, user: UserProfile, language: String): Boolean {
        val updated = account.updateLanguage(address, user, language)
        if (updated is ApiResult.Success && store.saveUser(updated.value) { open === current }) {
            show(current, signedIn(current, updated.value))
        }
        return updated is ApiResult.Success
    }

    /** The loads have a scope of their own below the app's: a failed one stops nothing else. */
    private fun newSession(unstored: UnstoredToken?) = DeviceSession(unstored, CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext.job)))

    /** H7: the load belongs to the session; [endSession] stops it before the signed-in texts are dropped. */
    private fun refreshTexts(current: OpenSession, address: ServerAddress) {
        current.session.textLoads.launch { texts.refresh(address, signedIn = open != null) }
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

    /**
     * Revoked, or already unknown to the server (404) or rejected (401): the token is gone either way. A 401 proves
     * nothing once [sender] is locked: the request may have been sent without the token.
     */
    private fun isRevoked(sender: OpenSession, result: ApiResult<Unit>): Boolean = when (result) {
        is ApiResult.Success -> true
        is ApiResult.Failure -> when ((result.error as? ApiError.Problem)?.status) {
            ApiCaller.HTTP_NOT_FOUND -> true
            ApiCaller.HTTP_UNAUTHORIZED -> open === sender
            else -> false
        }
    }
}

/**
 * A session of this device from its sign-in (or the start of the app that found it stored) to its end, locked or not.
 * Compared by identity: signing in again makes a new one.
 *
 * @param unstored H2: the keystore could not seal the token at sign-in; the session lasts only while the app runs
 * @param textLoads the scope of the text loads started for this session (H7)
 */
private class DeviceSession(val unstored: UnstoredToken?, val textLoads: CoroutineScope)

/** An unlocked stretch of [session] with its plain token, from sign-in or unlocking to locking; compared by identity. */
private class OpenSession(val session: DeviceSession, val token: String)

/** The id and name of a token that is known only in memory (H2). */
private data class UnstoredToken(val id: Long, val name: String)
