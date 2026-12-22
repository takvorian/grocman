@file:OptIn(ExperimentalCoroutinesApi::class)

package de.tiktak.grocman.core.session

import de.tiktak.grocman.core.i18n.generated.TextKeys
import de.tiktak.grocman.core.security.KeyProtection
import de.tiktak.grocman.core.security.LockDelay
import de.tiktak.grocman.core.storage.OrphanedToken
import de.tiktak.grocman.testing.FakeServer
import de.tiktak.grocman.testing.Hold
import de.tiktak.grocman.testing.ServerJson
import de.tiktak.grocman.testing.SessionFixture
import de.tiktak.grocman.testing.eventually
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A00.11, A01.2, A01.6: what happens to the session while an action of it waits (for the store, the server, the unlock
 * dialog) wins: a result of a session that is locked, ended or replaced meanwhile changes neither the state nor what
 * is stored. Each test holds the action at its waiting point.
 */
class SessionRaceTest {

    private fun raceTest(block: suspend TestScope.(SessionFixture) -> Unit) = runTest(UnconfinedTestDispatcher()) {
        SessionFixture(backgroundScope).use { block(it) }
    }

    // --- refreshUser ---------------------------------------------------------------------------------------------

    @Test
    fun `A00_11 locking while the refreshed user is saved stays locked`() = refreshing { lock() }

    @Test
    fun `A01_6 signing out while the refreshed user is saved stays signed out`() = refreshing { signOutNow() }

    @Test
    fun `A01_2 a 401 while the refreshed user is saved stays signed out`() = refreshing { rejectToken() }

    private fun refreshing(meanwhile: suspend SessionFixture.() -> Unit) = raceTest { f ->
        f.signedInWithUnlocking()
        val saving = f.sessionData.afterWrite.holdNext()

        assertInterruptionWins(f, saving, meanwhile) { f.session.refreshUser() }
    }

    @Test
    fun `A00_11 an answer from before locking does not replace the user read after unlocking`() = raceTest { f ->
        f.signedInWithUnlocking()
        f.server.on("GET", ME, FakeServer.json(200, ServerJson.me(displayName = "Old", language = "en")))
        f.server.on("GET", ME, FakeServer.json(200, ServerJson.me(displayName = "New", language = "en")))
        val late = f.server.holdNext("GET", ME)
        val refresh = launch { f.session.refreshUser() }
        late.awaitArrival()
        f.lock()
        f.returnToForeground()
        assertEquals(UnlockResult.UNLOCKED, f.session.unlock())
        f.awaitState { it.displayName == "New" }

        late.release()
        eventually { refresh.join() }

        assertEquals("New", f.session.state.value.displayName)
        assertEquals("New", f.store.load()!!.user!!.displayName)
    }

    @Test
    fun `A01_2 A01_6 an answer for the previous user does not replace the user signed in since`() = raceTest { f ->
        f.signedInWithUnlocking()
        val late = f.server.holdNext("GET", ME)
        val refresh = launch { f.session.refreshUser() }
        late.awaitArrival()
        f.signOutNow()
        f.signInAsSam()

        late.release()
        eventually { refresh.join() }

        f.assertSamIsSignedIn()
    }

    // --- changePassword / enterFullAccess ------------------------------------------------------------------------

    @Test
    fun `W01_3 A00_11 locking after the password change stays locked`() = changingPassword { lock() }

    @Test
    fun `W01_3 A01_6 signing out after the password change stays signed out`() = changingPassword { signOutNow() }

    @Test
    fun `W01_3 A01_2 a 401 after the password change stays signed out`() = changingPassword { rejectToken() }

    private fun changingPassword(meanwhile: suspend SessionFixture.() -> Unit) = raceTest { f ->
        f.signedInWithUnlocking()
        f.requirePasswordChange()
        f.server.on("PUT", "$ME/password", FakeServer.noContent())
        val saving = f.sessionData.afterWrite.holdNext()

        assertInterruptionWins(f, saving, meanwhile) { f.session.changePassword("initial", "a new password") }
    }

    // --- chooseLanguage / saveLanguage ---------------------------------------------------------------------------

    @Test
    fun `A00_5 A00_11 locking while the user with the new language is saved stays locked`() = savingLanguage { lock() }

    @Test
    fun `A00_5 A01_6 signing out while the user with the new language is saved stays signed out`() = savingLanguage { signOutNow() }

    @Test
    fun `A00_5 A01_2 a 401 while the user with the new language is saved stays signed out`() = savingLanguage { rejectToken() }

    private fun savingLanguage(meanwhile: suspend SessionFixture.() -> Unit) = raceTest { f ->
        f.signedInWithUnlocking()
        val saving = f.sessionData.afterWrite.holdNext()

        assertInterruptionWins(f, saving, meanwhile) { f.session.chooseLanguage("de") }
    }

    @Test
    fun `A00_5 A00_11 a language answer after locking stays locked`() = lateLanguageAnswer { lock() }

    @Test
    fun `A00_5 A01_6 a language answer after signing out stores no user`() = lateLanguageAnswer { signOutNow() }

    @Test
    fun `A00_5 A01_2 a language answer after a 401 stores no user`() = lateLanguageAnswer { rejectToken() }

    private fun lateLanguageAnswer(meanwhile: suspend SessionFixture.() -> Unit) = raceTest { f ->
        f.signedInWithUnlocking()
        val answer = f.server.holdNext("PATCH", ME)

        assertInterruptionWins(f, answer, meanwhile) { f.session.chooseLanguage("de") }
    }

    @Test
    fun `A00_5 A01_6 a language answer for the previous user does not replace the user signed in since`() = raceTest { f ->
        f.signedInWithUnlocking()
        val answer = f.server.holdNext("PATCH", ME)
        val choice = launch { f.session.chooseLanguage("en") }
        answer.awaitArrival()
        f.signOutNow()
        f.signInAsSam()

        answer.release()
        eventually { choice.join() }

        f.assertSamIsSignedIn()
    }

    // --- acceptUnlockOffer / setUnlockEnabled --------------------------------------------------------------------

    @Test
    fun `A01_1 A00_11 locking while the accepted offer is stored stays locked`() = acceptingOffer { lock() }

    @Test
    fun `A01_1 A01_6 signing out while the accepted offer is stored stays signed out`() = acceptingOffer { signOutNow() }

    @Test
    fun `A01_1 A01_2 a 401 while the accepted offer is stored stays signed out`() = acceptingOffer { rejectToken() }

    private fun acceptingOffer(meanwhile: suspend SessionFixture.() -> Unit) = raceTest { f ->
        f.signedIn(ServerJson.me(language = "en"))
        f.setLockDelay(LockDelay.IMMEDIATELY)
        val storing = f.settingsData.afterWrite.holdNext()

        assertInterruptionWins(f, storing, meanwhile) { f.session.acceptUnlockOffer() }
    }

    @Test
    fun `A01_1 A01_2 a dialog confirmed after a 401 protects nothing of the next user's session`() = raceTest { f ->
        f.signedIn(ServerJson.me(language = "en"))
        val dialog = Hold()
        f.authenticator.whileShown = { dialog.suspendCaller() }
        val accepting = launch { f.session.acceptUnlockOffer() }
        dialog.awaitArrival()
        f.rejectToken()
        f.signInAsSam()

        dialog.release()
        eventually { accepting.join() }

        f.assertSamIsSignedIn()
        assertFalse(f.settings.current().unlockEnabled)
        val restarted = f.restarted(backgroundScope)
        restarted.session.start()
        assertEquals(SAM_TOKEN, restarted.session.bearerToken())
    }

    @Test
    fun `A01_1 A01_2 an offer stored before a 401 changes neither setting nor key of the next user's session`() = raceTest { f ->
        f.signedIn(ServerJson.me(language = "en"))
        val storing = f.sessionData.afterWrite.holdNext()
        val accepting = launch { f.session.acceptUnlockOffer() }
        storing.awaitArrival()
        f.rejectToken()
        f.signInAsSam()

        storing.release()
        eventually { accepting.join() }

        f.assertSamIsSignedIn()
        assertFalse(f.settings.current().unlockEnabled)
        assertTrue(f.keys.hasKey(KeyProtection.DEVICE))
    }

    @Test
    fun `A01_6 A00_11 locking before switching off is stored keeps the token protected`() = raceTest { f ->
        f.signedInWithUnlocking()
        val storing = f.sessionData.beforeWrite.holdNext()

        assertInterruptionWins(f, storing, { lock() }) { f.session.setUnlockEnabled(false) }

        assertEquals(KeyProtection.USER_AUTHENTICATION, f.store.load()!!.token.protection)
        assertTrue(f.settings.current().unlockEnabled)
        assertTrue(f.keys.hasKey(KeyProtection.USER_AUTHENTICATION))
    }

    @Test
    fun `A01_6 A00_11 locking after switching off is stored completes it`() = raceTest { f ->
        f.signedInWithUnlocking()
        val storing = f.sessionData.afterWrite.holdNext()

        assertInterruptionWins(f, storing, { lock() }) { f.session.setUnlockEnabled(false) }

        assertEquals(KeyProtection.DEVICE, f.store.load()!!.token.protection)
        assertFalse(f.settings.current().unlockEnabled)
        assertEquals(UnlockResult.UNLOCKED, f.session.unlock())
        assertEquals(TOKEN, f.session.bearerToken())
    }

    // --- unlock --------------------------------------------------------------------------------------------------

    @Test
    fun `A00_11 locking again before the unlocked session is shown stays locked`() = raceTest { f ->
        f.signedInWithUnlocking()
        f.lock()
        f.returnToForeground()
        val opening = CompletableDeferred<Hold>()
        f.authenticator.whileShown = { opening.complete(f.settingsData.beforeRead.holdNext()) }
        var result: UnlockResult? = null
        val unlocking = launch { result = f.session.unlock() }
        val opened = eventually { opening.await() }
        opened.awaitArrival()
        assertEquals(TOKEN, f.session.bearerToken())
        f.goToBackground()

        opened.release()
        eventually { unlocking.join() }

        assertEquals(SessionState.Locked, f.session.state.value)
        assertNull(f.session.bearerToken())
        assertEquals(UnlockResult.UNLOCKED, result)
    }

    @Test
    fun `A00_11 A01_6 a dialog confirmed after the session was given up does not bring it back`() = raceTest { f ->
        f.signedInWithUnlocking()
        f.lock()
        f.returnToForeground()
        val dialog = Hold()
        f.authenticator.whileShown = { dialog.suspendCaller() }
        var result: UnlockResult? = null
        val unlocking = launch { result = f.session.unlock() }
        dialog.awaitArrival()
        f.session.signInWithPasswordInstead()

        dialog.release()
        eventually { unlocking.join() }

        assertEquals(SessionState.SignedOut(null), f.session.state.value)
        assertNull(f.session.bearerToken())
        assertEquals(UnlockResult.SIGNED_OUT, result)
    }

    // --- signOut -------------------------------------------------------------------------------------------------

    @Test
    fun `A01_6 A00_11 locking while the token is revoked does not stop the sign-out`() = raceTest { f ->
        f.signedInWithUnlocking()
        f.server.on("DELETE", OWN_TOKEN, FakeServer.noContent())
        val answer = f.server.holdNext("DELETE", OWN_TOKEN)
        val signingOut = launch { f.session.signOut() }
        answer.awaitArrival()
        f.lock()

        answer.release()
        eventually { signingOut.join() }

        assertEquals(SessionState.SignedOut(SignOutNotice.SignedOut), f.session.state.value)
        assertEquals(listOf(SessionEnd.SIGNED_OUT), f.endedSessions)
        assertTrue(f.sessionData.data.first().asMap().isEmpty())
    }

    @Test
    fun `H6 A00_11 a revocation sent without the token because the app locked is no proof, the token is remembered`() = raceTest { f ->
        f.signedInWithUnlocking()
        f.server.on("DELETE", OWN_TOKEN, FakeServer.problem(401, "UNAUTHENTICATED"))
        f.cache.awaitStored() // The next request is the revocation.
        f.beforeTokenIsRead = { f.visibility.background() }

        val notice = f.session.signOut()

        assertNull(f.server.requestsTo("DELETE", OWN_TOKEN).single().headers["Authorization"])
        assertEquals(SignOutNotice.SignedOutOffline("Example Phone 1"), notice)
        assertEquals(setOf(OrphanedToken(f.address.value, 7, 42)), f.store.orphanedTokens())
    }

    @Test
    fun `A01_2 A01_6 a sign-out overtaken by a 401 does not end the session signed in since`() = raceTest { f ->
        f.signedInWithUnlocking()
        f.server.on("DELETE", OWN_TOKEN, FakeServer.noContent())
        val answer = f.server.holdNext("DELETE", OWN_TOKEN)
        val signingOut = launch { f.session.signOut() }
        answer.awaitArrival()
        f.rejectToken()
        f.signInAsSam()

        answer.release()
        eventually { signingOut.join() }

        f.assertSamIsSignedIn()
        assertEquals(listOf(SessionEnd.TOKEN_LOST), f.endedSessions)
    }

    @Test
    fun `A01_6 a sign-out whose screen goes away while the session is forgotten completes`() = raceTest { f ->
        f.signedInWithUnlocking()
        f.server.on("DELETE", OWN_TOKEN, FakeServer.noContent())
        // The first change drops the entry of the revoked token, the second one forgets the session.
        val dropping = f.sessionData.afterWrite.holdNext()
        val signingOut = launch { f.session.signOut() }
        dropping.awaitArrival()
        val forgetting = f.sessionData.afterWrite.holdNext()
        dropping.release()
        forgetting.awaitArrival()

        signingOut.cancel()
        forgetting.release()
        eventually { signingOut.join() }

        assertEquals(SessionState.SignedOut(SignOutNotice.SignedOut), f.session.state.value)
        assertEquals(listOf(SessionEnd.SIGNED_OUT), f.endedSessions)
    }

    // --- answers about another token -----------------------------------------------------------------------------

    @Test
    fun `A01_2 a 401 for the previous session's token does not end the session signed in since`() = raceTest { f ->
        f.signedInWithUnlocking()
        val answer = f.holdRejectedCall()
        val call = launch { f.listOwnTokens() }
        answer.awaitArrival()
        f.signOutNow()
        f.signInAsSam()

        answer.release()
        eventually { call.join() }
        f.requirePasswordChange() // Events are handled in order: the 401 has been dealt with by now.

        assertEquals(SAM_TOKEN, f.session.bearerToken())
        assertEquals("Sam", f.session.state.value.displayName)
    }

    @Test
    fun `A01_2 A00_11 a 401 for a request sent while locked does not end the session unlocked since`() = raceTest { f ->
        f.signedInWithUnlocking()
        f.lock()
        f.returnToForeground()
        val answer = f.holdRejectedCall()
        val call = launch { f.listOwnTokens() }
        answer.awaitArrival()
        f.server.on("GET", ME, FakeServer.json(200, ServerJson.me(displayName = "New", language = "en")))
        f.session.unlock()
        f.awaitState { it.displayName == "New" } // The refresh after unlocking is over and changes nothing any more.

        answer.release()
        eventually { call.join() }
        f.requirePasswordChange() // Events are handled in order: the 401 has been dealt with by now.

        assertEquals(TOKEN, f.session.bearerToken())
    }

    // --- texts ---------------------------------------------------------------------------------------------------

    @Test
    fun `H7 A01_6 texts still loading when the session ends are not stored afterwards`() = raceTest { f ->
        f.prepareSignIn(ServerJson.me(language = "en"))
        f.session.start()
        f.server.on("GET", "/api/v1/i18n/en", FakeServer.json(200, ServerJson.texts("android.nav.start" to "Home")))
        val answer = f.server.holdNext("GET", "/api/v1/i18n/en")
        val idle = backgroundScope.coroutineContext.job.children.count()
        f.session.signIn(f.address, "alex", "secret")
        answer.awaitArrival()

        f.signOutNow()

        assertEquals("no text load outlives the session", idle, backgroundScope.coroutineContext.job.children.count())
        answer.release()
        assertTrue(f.cache.textsOf("en").isEmpty())
        assertEquals("Start", f.texts.texts.value[TextKeys.ANDROID_NAV_START])
    }

    // --- helpers -------------------------------------------------------------------------------------------------

    /**
     * Starts [action], waits until it is held at [held], lets [meanwhile] happen and the action go on: the state is
     * still what [meanwhile] made it, without a token in memory, and an ended session leaves nothing on the device.
     */
    private suspend fun TestScope.assertInterruptionWins(
        f: SessionFixture,
        held: Hold,
        meanwhile: suspend SessionFixture.() -> Unit,
        action: suspend () -> Unit,
    ) {
        val running = launch { action() }
        held.awaitArrival()
        f.meanwhile()
        val state = f.session.state.value

        held.release()
        eventually { running.join() }

        assertEquals(state, f.session.state.value)
        assertNull(f.session.bearerToken())
        if (state is SessionState.SignedOut) {
            assertTrue(f.sessionData.data.first().asMap().isEmpty())
            assertFalse(f.settings.current().unlockEnabled)
        }
    }

    private suspend fun SessionFixture.signedInWithUnlocking() {
        signedIn(ServerJson.me(language = "en"))
        assertTrue(session.acceptUnlockOffer())
        setLockDelay(LockDelay.IMMEDIATELY)
    }

    private suspend fun SessionFixture.lock() {
        goToBackground()
        assertEquals(SessionState.Locked, session.state.value)
    }

    private suspend fun SessionFixture.signOutNow() {
        server.on("DELETE", OWN_TOKEN, FakeServer.noContent())
        assertEquals(SignOutNotice.SignedOut, session.signOut())
    }

    private suspend fun SessionFixture.rejectToken() {
        server.on("GET", TOKENS, FakeServer.problem(401, "UNAUTHENTICATED"))
        listOwnTokens()
        awaitState { it == SessionState.SignedOut(SignOutNotice.SessionEnded) }
    }

    private suspend fun SessionFixture.requirePasswordChange() {
        server.on("GET", TOKENS, FakeServer.problem(403, "PASSWORD_CHANGE_REQUIRED"))
        listOwnTokens()
        awaitState { it is SessionState.PasswordChangeRequired }
    }

    private fun SessionFixture.holdRejectedCall(): Hold {
        server.on("GET", TOKENS, FakeServer.problem(401, "UNAUTHENTICATED"))
        return server.holdNext("GET", TOKENS)
    }

    private suspend fun SessionFixture.listOwnTokens() {
        caller.call { apis.forServer(address).auth.listOwnTokens() }
    }

    private suspend fun SessionFixture.signInAsSam() {
        prepareSignIn(ServerJson.me(id = 8, username = "sam", displayName = "Sam", language = "en"), tokenId = 43, token = SAM_TOKEN)
        assertTrue(session.signIn(address, "sam", "secret") is SignInResult.Success)
    }

    private suspend fun SessionFixture.assertSamIsSignedIn() {
        assertEquals("Sam", session.state.value.displayName)
        assertEquals(SAM_TOKEN, session.bearerToken())
        val stored = store.load()!!
        assertEquals(43L, stored.tokenId)
        assertEquals("Sam", stored.user!!.displayName)
        assertEquals(KeyProtection.DEVICE, stored.token.protection)
    }

    private val SessionState.displayName: String?
        get() = when (this) {
            is SessionState.SignedIn -> user.displayName
            is SessionState.UnlockOffer -> user.displayName
            is SessionState.PasswordChangeRequired -> user.displayName
            else -> null
        }

    private companion object {
        const val ME = "/api/v1/me"
        const val TOKENS = "$ME/tokens"
        const val OWN_TOKEN = "$TOKENS/42"
        const val TOKEN = "gms_secret"
        const val SAM_TOKEN = "gms_sam"
    }
}
