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
import kotlinx.coroutines.CompletableJob
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    private val events: SessionEvents,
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

    /** The end of a session that is running ([endSession]); `null` otherwise. */
    private var ending: CompletableJob? = null

    /** Held by whatever begins a session: the start of the app and a sign-in, one after the other. */
    private val entering = Mutex()

    init {
        scope.launch { events.flow.collect(::onSessionReport) }
        // H4: the lock settings are kept in memory, so that the return decides the lock without reading the store.
        scope.launch { settings.settings.collect(::onLockSettings) }
        scope.launch { visibility.changes().collect(::onVisibilityChange) }
    }

    override fun bearerToken(): String? = open?.token

    /**
     * Reads the stored session at app start: signed out, locked, or (unlocking off) signed in. Runs once
     * and to its end, also when the caller goes away: the app would otherwise stay on its start screen.
     */
    suspend fun start() {
        if (state.value != SessionState.Starting) {
            return
        }
        withContext(NonCancellable) {
            entering.withLock {
                if (state.value == SessionState.Starting) {
                    showStoredSession()
                }
            }
        }
    }

    private suspend fun showStoredSession() {
        val stored = store.load()
        if (stored == null) {
            mutableState.value = SessionState.SignedOut()
            return
        }
        val found = DeviceSession(unstored = null, scope).also { session = it }
        if (stored.token.protection == KeyProtection.USER_AUTHENTICATION) {
            mutableState.value = SessionState.Locked
        } else {
            resume(found, stored, vault.openWithoutDialog(stored.token))
        }
    }

    /**
     * Signs in (A01.1). From the request on it runs to its end, also when the caller goes away: the server may already
     * have issued a token, which must be stored and shown or it would stay valid there while the device has forgotten
     * it. Only the death of the process between the server's answer and the store can still lose one; it then stays
     * valid until it expires or is revoked on the web.
     */
    suspend fun signIn(address: ServerAddress, username: String, password: String): SignInResult = withContext(NonCancellable) {
        entering.withLock {
            ending?.join()
            if (session != null) {
                return@withLock SignInResult.AlreadySignedIn
            }
            val deviceName = DeviceNames.of(device)
            val result = signInService.signIn(address, username, password, deviceName)
            if (result is SignInResult.Success) {
                establish(address, result, deviceName)
            }
            result
        }
    }

    /**
     * `PUT /me/password` while the change is pending; afterwards the session continues (W01.3), also if the app has
     * locked and unlocked meanwhile. Runs to its end when the caller goes away, or the screen would keep asking for a
     * change that has been made. If the user cannot be read afterwards, the change still counts: the session goes on
     * with the user it knows, and the next refresh reads the user again.
     */
    suspend fun changePassword(current: String, new: String): ApiResult<Unit> = withContext(NonCancellable) {
        val before = open
        val address = serverAddress()
        if (before == null || address == null || open !== before) {
            return@withContext ApiResult.Failure(ApiError.NoConnection)
        }
        val user = currentUser()?.copy(mustChangePassword = false)
        val result = account.changePassword(address, current, new)
        if (result is ApiResult.Failure || session !== before.session) {
            return@withContext result
        }
        before.session.passwordChangePending = false
        events.passwordChanged()
        // Also when locked meanwhile: unlocking without connection must not ask for the change again.
        user?.let { store.saveUser(it) { session === before.session } }
        val changed = open?.takeIf { it.session === before.session } ?: return@withContext result
        val known = (account.me(address) as? ApiResult.Success)?.value ?: user
        known?.let { enterFullAccess(changed, it, offerUnlock = true) }
        result
    }

    /** Opens the token with the system dialog (A00.11). */
    suspend fun unlock(): UnlockResult {
        val locked = session ?: return noSessionToUnlock()
        val stored = store.load()
        if (stored == null) {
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

    private suspend fun noSessionToUnlock(): UnlockResult {
        val running = ending
        if (running == null) {
            mutableState.value = SessionState.SignedOut(SignOutNotice.SessionEnded)
        } else {
            running.join()
        }
        return UnlockResult.SIGNED_OUT
    }

    /** From the lock screen: forget the locked token and sign in with the password again. */
    suspend fun signInWithPasswordInstead() {
        val locked = session ?: return
        val stored = store.load()
        endSession(locked, orphan = stored?.let { orphanOf(it.tokenId, it.user) }, notice = null, end = SessionEnd.TOKEN_LOST)
    }

    /** Accepts the offer after the first sign-in: protect the token with the unlock key (A00.11). */
    suspend fun acceptUnlockOffer(): Boolean {
        val offered = open ?: return false
        val user = (state.value as? SessionState.UnlockOffer)?.user ?: return false
        return setUnlockEnabled(true) { show(offered, signedIn(offered, user)) }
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
     * neither locking nor the end of the screen that asked for it: token, setting and key never disagree.
     */
    suspend fun setUnlockEnabled(enabled: Boolean): Boolean = setUnlockEnabled(enabled) {}

    private suspend fun setUnlockEnabled(enabled: Boolean, onSwitched: () -> Unit): Boolean {
        val current = open ?: return false
        if (current.session.unstored != null) {
            return false
        }
        val sealed = if (enabled) {
            (appLock.whilePrompting { vault.sealWithUnlockKey(current.token, promptTexts(TextKeys.ANDROID_UNLOCK_SETUP_TITLE)) } as? SealResult.Sealed)?.token
                ?.also { appLock.onAuthenticated() }
                ?: return false
        } else {
            (vault.sealWithDeviceKey(current.token) as? SealResult.Sealed)?.token ?: return false
        }
        return withContext(NonCancellable) {
            val switched = store.saveToken(sealed) { open === current } &&
                settings.setUnlockEnabled(enabled) { session === current.session } &&
                session === current.session
            if (switched) {
                vault.deleteKey(if (enabled) KeyProtection.DEVICE else KeyProtection.USER_AUTHENTICATION)
                onSwitched()
            }
            switched
        }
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
        if (open !== current) {
            return false
        }
        refreshTexts(current, address)
        return saveLanguage(current, address, user, language)
    }

    /** Signs out: revokes the device's own token on the server, then forgets it in any case. */
    suspend fun signOut(): SignOutNotice {
        val leaving = session
        if (leaving == null) {
            ending?.join()
            return (state.value as? SessionState.SignedOut)?.notice ?: SignOutNotice.SignedOut
        }
        val stored = store.load()
        val known = stored?.let { UnstoredToken(it.tokenId, it.tokenName) } ?: leaving.unstored
        val user = stored?.user ?: currentUser()
        val address = serverAddress()
        // Without the token in memory (locked) the server would answer 401 to any request: that proves nothing.
        val unlocked = open?.takeIf { it.session === leaving }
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
     * A00.11: settings that change while the app is in the background (chosen right before leaving) apply at once, the
     * delay measured from leaving. If they arrive only after the return, the return was decided with the old ones, and
     * the new ones apply from the next time the app leaves.
     */
    private fun onLockSettings(changed: DeviceSettings) {
        lockSettings = changed
        if (appLock.isInBackground) {
            lockWhenDue()
        }
    }

    /**
     * A00.11 / H4: the plain token leaves memory in the background: at once with the delay "immediately", otherwise
     * when the delay has passed (timer on the app scope). The check on return is the safety net for a timer that did
     * not run (deep sleep, process frozen).
     */
    private fun onVisibilityChange(visibility: Visibility) {
        if (visibility == Visibility.BACKGROUND) {
            appLock.onBackground(tokenInMemory = open != null)
            lockWhenDue()
        } else {
            lockTimer?.cancel()
            lockIf(appLock.shouldLockOnReturn(lockSettings.unlockEnabled, lockSettings.lockDelay))
            rereadPendingPasswordChange()
        }
    }

    /** W01.3: an administrator may have lifted the change meanwhile; asked once per return, as nothing else asks. */
    private fun rereadPendingPasswordChange() {
        if (state.value is SessionState.PasswordChangeRequired) {
            open?.let { it.work.launch { refreshUser(it) } }
        }
    }

    /** In the background: locks now if the delay has passed since leaving, else starts the timer for the rest of it. */
    private fun lockWhenDue() {
        lockTimer?.cancel()
        val current = lockSettings
        lockIf(appLock.isLockDue(current.unlockEnabled, current.lockDelay))
        if (current.unlockEnabled && open != null) {
            lockTimer = scope.launch {
                appLock.awaitDelay(current.lockDelay)
                lockIf(appLock.isLockDue(current.unlockEnabled, current.lockDelay))
            }
        }
    }

    private fun lockIf(due: Boolean) {
        val unlocked = open
        if (due && unlocked != null) {
            open = null
            unlocked.work.cancel()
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
        if (open !== current) {
            return
        }
        val asked = asking(current)
        val me = account.me(address)
        if (me is ApiResult.Success) {
            onUserAnswer(current, me.value, asked)
        }
    }

    private fun asking(current: OpenSession) = Asked(events.passwordChanges, current.session.passwordDemands)

    /**
     * Stores and shows the user as the server answered to a request sent at [asked]. An answer from before a password
     * change is out of date (W01.3) and dropped like one of another session; one from before the server's latest demand
     * for a change does not take the demand back.
     */
    private suspend fun onUserAnswer(current: OpenSession, user: UserProfile, asked: Asked) {
        val valid = { open === current && events.passwordChanges == asked.passwordChanges }
        if (valid()) {
            when {
                user.mustChangePassword -> current.session.demandPasswordChange()
                current.session.passwordDemands == asked.passwordDemands -> current.session.passwordChangePending = false
            }
        }
        val known = if (current.session.passwordChangePending) user.copy(mustChangePassword = true) else user
        if (store.saveUser(known, valid) && valid()) {
            show(current, stateFor(current, known))
        }
    }

    private suspend fun establish(address: ServerAddress, result: SignInResult.Success, deviceName: String) {
        val response = result.response
        val user = UserProfile.of(response.user)
        settings.setServerAddress(address)
        settings.setUnlockEnabled(false)
        val sealed = vault.sealWithDeviceKey(response.token)
        val unstored = UnstoredToken(response.accessToken.id, deviceName).takeUnless { sealed is SealResult.Sealed }
        val signedIn = OpenSession(DeviceSession(unstored, scope), response.token)
        if (sealed is SealResult.Sealed) {
            store.save(StoredSession(sealed.token, response.accessToken.id, deviceName, user))
        } else {
            // H2 / H6: lost with the process unless revoked; the next sign-in of this user revokes it.
            store.rememberOrphanedToken(OrphanedToken(address.value, user.id, response.accessToken.id))
        }
        session = signedIn.session
        open = signedIn
        signedIn.work.launch { revokeOrphanedTokens(signedIn, address, user, ownToken = response.accessToken.id) }
        if (user.mustChangePassword) {
            signedIn.session.demandPasswordChange()
            show(signedIn, SessionState.PasswordChangeRequired(user))
        } else {
            enterFullAccess(signedIn, user, offerUnlock = true)
        }
    }

    private suspend fun enterFullAccess(current: OpenSession, user: UserProfile, offerUnlock: Boolean) {
        val address = serverAddress()
        val chosen = texts.language.value
        val synced = if (address != null && user.language != chosen && open === current) {
            (account.updateLanguage(address, user, chosen) { open === current } as? ApiResult.Success)?.value ?: user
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
            is OpenResult.Opened -> if (session === found && open == null) {
                resumeOpened(OpenSession(found, opened.token), stored)
            }
            OpenResult.KeyInvalidated ->
                endSession(found, orphan = orphanOf(stored.tokenId, stored.user), notice = SignOutNotice.KeyInvalidated, end = SessionEnd.TOKEN_LOST)
            OpenResult.UsePassword ->
                endSession(found, orphan = orphanOf(stored.tokenId, stored.user), notice = null, end = SessionEnd.TOKEN_LOST)
            OpenResult.Cancelled, is OpenResult.Refused -> Unit
        }
    }

    /** The token enters memory and its session is shown in one step, so no exit leaves the one without the other. */
    private suspend fun resumeOpened(resumed: OpenSession, stored: StoredSession) {
        open = resumed
        appLock.onAuthenticated()
        val user = stored.user
        if (user != null) {
            // Shown at once, also offline; permissions and pending password change are refreshed meanwhile.
            show(resumed, stateFor(resumed, user))
            resumed.work.launch { refreshUser(resumed) }
        }
        if (appLock.isInBackground) {
            lockWhenDue()
        }
        // Q-I18N-3: texts loaded while locked could only be the anonymous ones; reload signed in (ETag).
        resumed.work.launch { serverAddress()?.let { refreshTexts(resumed, it) } }
        if (user == null) {
            resumeWithoutUser(resumed)
        }
    }

    /** Nothing to show until the server has answered: without an answer the session ends, whatever the caller does. */
    private suspend fun resumeWithoutUser(resumed: OpenSession) = withContext(NonCancellable) {
        refreshUser(resumed)
        if (open === resumed && currentUser() == null) {
            endSession(resumed.session, orphan = null, notice = SignOutNotice.SessionEnded, end = SessionEnd.TOKEN_LOST)
        }
    }

    /**
     * Shows [next], a state of the unlocked session [current], if that session is still in force and unlocked. While a
     * password change is pending, every such state is the password change (W01.3).
     */
    private fun show(current: OpenSession, next: SessionState) {
        if (open !== current) {
            return
        }
        val user = userOf(next)?.takeIf { current.session.passwordChangePending }
        mutableState.value = user?.let { SessionState.PasswordChangeRequired(it.copy(mustChangePassword = true)) } ?: next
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
            SessionEvent.PASSWORD_CHANGE_REQUIRED -> if (report.passwordChanges == events.passwordChanges) {
                current.session.demandPasswordChange()
                show(current, state.value)
            }
        }
    }

    /**
     * Ends [leaving] and forgets it on the device, once: a caller that comes while an end is running waits for it, one
     * whose session has ended does nothing. The sign-in screen appears with the last step, and [signIn] waits for it.
     * Once begun it runs to its end, also when the screen that asked for it goes away: a half-ended session would stay
     * on the screen without a token. For the same reason a step that fails stops neither the others nor the end; the
     * failure surfaces afterwards.
     */
    private suspend fun endSession(leaving: DeviceSession, orphan: OrphanedToken?, notice: SignOutNotice?, end: SessionEnd) {
        ending?.join()
        if (session !== leaving) {
            return
        }
        val running = Job().also { ending = it }
        session = null
        open = null
        withContext(NonCancellable) {
            val forgetting = listOf<suspend () -> Unit>(
                { leaving.work.coroutineContext.job.cancelAndJoin() },
                { store.clear(orphan) },
                { texts.forgetSignedInTexts() },
                { vault.deleteKeys() },
                { settings.setUnlockEnabled(false) },
            ) + endListeners.map { listener -> suspend { listener.onSessionEnded(end) } }
            val failures = forgetting.mapNotNull { step -> runCatching { step() }.exceptionOrNull() }
            mutableState.value = SessionState.SignedOut(notice)
            ending = null
            running.complete()
            failures.firstOrNull()?.let { throw it }
        }
    }

    /**
     * Tokens that could not be revoked are revoked by the next session of the same user on the same server (H6, best
     * effort); entries of other users or servers stay untouched.
     */
    private suspend fun revokeOrphanedTokens(current: OpenSession, address: ServerAddress, user: UserProfile, ownToken: Long) {
        store.orphanedTokens()
            .filter { it.server == address.value && it.userId == user.id && it.tokenId != ownToken }
            .filter { open === current && isRevoked(current, account.revokeToken(address, it.tokenId)) }
            .forEach { store.forgetOrphanedTokens(setOf(it)) }
    }

    private suspend fun orphanOf(tokenId: Long, user: UserProfile?): OrphanedToken? {
        val address = serverAddress() ?: return null
        return user?.let { OrphanedToken(address.value, it.id, tokenId) }
    }

    private suspend fun saveLanguage(current: OpenSession, address: ServerAddress, user: UserProfile, language: String): Boolean {
        val asked = asking(current)
        val updated = account.updateLanguage(address, user, language) { open === current }
        if (updated is ApiResult.Success) {
            onUserAnswer(current, updated.value, asked)
        }
        return updated is ApiResult.Success
    }

    /**
     * H7: the load belongs to the unlocked session. Locking stops it, because its next request would go out without the
     * token and bring the anonymous texts; [endSession] waits for it before the signed-in texts are dropped.
     */
    private fun refreshTexts(current: OpenSession, address: ServerAddress) {
        current.work.launch { texts.refresh(address, signedIn = true) }
    }

    private fun currentUser(): UserProfile? = userOf(state.value)

    private fun userOf(shown: SessionState): UserProfile? = when (shown) {
        is SessionState.SignedIn -> shown.user
        is SessionState.UnlockOffer -> shown.user
        is SessionState.PasswordChangeRequired -> shown.user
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
 */
private class DeviceSession(val unstored: UnstoredToken?, appScope: CoroutineScope) {
    /** What runs for this session beside its callers; a scope of its own, so a failure stops nothing else. */
    val work = childScope(appScope)

    /**
     * W01.3: the server demands a password change. Taken back only by a successful change, or by the server's answer to
     * a request sent after its latest demand.
     */
    var passwordChangePending = false

    /** How often the server has demanded a change; tells which answers are older than the latest demand. */
    var passwordDemands = 0
        private set

    fun demandPasswordChange() {
        passwordChangePending = true
        passwordDemands++
    }
}

/** An unlocked stretch of [session] with its plain token, from sign-in or unlocking to locking; compared by identity. */
private class OpenSession(val session: DeviceSession, val token: String) {
    /** What needs the token; locking cancels it. */
    val work = childScope(session.work)
}

private fun childScope(parent: CoroutineScope) =
    CoroutineScope(parent.coroutineContext + SupervisorJob(parent.coroutineContext.job))

/** What was known about the password when a request was sent. */
private class Asked(val passwordChanges: Int, val passwordDemands: Int)

/** The id and name of a token that is known only in memory (H2). */
private data class UnstoredToken(val id: Long, val name: String)
