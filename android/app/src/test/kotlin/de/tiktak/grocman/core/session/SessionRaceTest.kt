@file:OptIn(ExperimentalCoroutinesApi::class)

package de.tiktak.grocman.core.session

import de.tiktak.grocman.core.i18n.generated.TextKeys
import de.tiktak.grocman.core.network.ApiResult
import de.tiktak.grocman.core.security.KeyProtection
import de.tiktak.grocman.core.security.LockDelay
import de.tiktak.grocman.core.storage.OrphanedToken
import de.tiktak.grocman.core.storage.StoredSession
import de.tiktak.grocman.testing.FakeServer
import de.tiktak.grocman.testing.Hold
import de.tiktak.grocman.testing.ServerJson
import de.tiktak.grocman.testing.SessionFixture
import de.tiktak.grocman.testing.eventually
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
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
        // The first write stores that the change is made, the second one the user read afterwards.
        val saving = f.sessionData.afterWrite.holdNext(skip = 1)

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

    // --- start ---------------------------------------------------------------------------------------------------

    @Test
    fun `A01_1 A00_11 a start whose screen goes away while an unusable key ends the session reaches the sign-in`() = raceTest { f ->
        f.signedIn(ServerJson.me(language = "en"))
        f.session.declineUnlockOffer()
        f.keys.invalidate(KeyProtection.DEVICE)
        val next = f.restarted(backgroundScope)
        next.settingsData.awaitDelivered()
        val reading = next.settingsData.beforeRead.holdNext()
        val starting = launch { next.session.start() }
        reading.awaitArrival()

        starting.cancel()
        reading.release()
        eventually { starting.join() }

        assertEquals(SessionState.SignedOut(SignOutNotice.KeyInvalidated), next.session.state.value)
        assertEquals(setOf(OrphanedToken(f.address.value, 7, 42)), next.store.orphanedTokens())
    }

    @Test
    fun `A01_1 a second start while the first one runs opens no second session`() = raceTest { f ->
        f.signedIn(ServerJson.me(language = "en"))
        f.session.declineUnlockOffer()
        f.cache.awaitStored() // What the sign-in started has read the store: the next reader is the start.
        val next = f.restarted(backgroundScope)
        val reading = next.sessionData.beforeRead.holdNext()
        val first = launch { next.session.start() }
        reading.awaitArrival()
        val second = launch(start = CoroutineStart.UNDISPATCHED) { next.session.start() }
        next.awaitRoundTrips()

        reading.release()
        eventually { first.join() }
        eventually { second.join() }

        assertTrue(next.session.state.value is SessionState.SignedIn)
        // The session shown is the one that is signed out: its token is revoked, not only forgotten.
        f.server.on("DELETE", OWN_TOKEN, FakeServer.noContent())
        assertEquals(SignOutNotice.SignedOut, next.session.signOut())
    }

    @Test
    fun `A01_1 a start that failed can be repeated`() = raceTest { f ->
        f.signedIn(ServerJson.me(language = "en"))
        f.session.declineUnlockOffer()
        val next = f.restarted(backgroundScope)
        next.keys.failure = IllegalStateException("keystore")
        assertTrue(runCatching { next.session.start() }.exceptionOrNull() is IllegalStateException)
        next.keys.failure = null

        next.session.start()

        assertTrue(next.session.state.value is SessionState.SignedIn)
        assertEquals(TOKEN, next.session.bearerToken())
    }

    // --- one end, one sign-in ------------------------------------------------------------------------------------

    @Test
    fun `A01_2 A01_6 a sign-out tapped while a 401 ends the session adds no second end`() = raceTest { f ->
        f.signedInWithUnlocking()
        val forgetting = f.holdEndBy401()
        var notice: SignOutNotice? = null
        val signingOut = launch(start = CoroutineStart.UNDISPATCHED) { notice = f.session.signOut() }
        f.awaitRoundTrips()
        assertNull("returned before the session had ended", notice)

        forgetting.release()
        eventually { signingOut.join() }

        f.assertEndedOnce(SessionEnd.TOKEN_LOST, SignOutNotice.SessionEnded)
        assertEquals(SignOutNotice.SessionEnded, notice)
        assertTrue("a rejected token needs no revocation", f.store.orphanedTokens().isEmpty())
    }

    @Test
    fun `A01_6 a second sign-out while the first one forgets the session waits for it`() = raceTest { f ->
        f.signedInWithUnlocking()
        f.server.on("DELETE", OWN_TOKEN, FakeServer.problem(503, "UNAVAILABLE"))
        val forgetting = f.sessionData.beforeWrite.holdNext()
        val first = launch { f.session.signOut() }
        forgetting.awaitArrival()
        var notice: SignOutNotice? = null
        val second = launch(start = CoroutineStart.UNDISPATCHED) { notice = f.session.signOut() }
        f.awaitRoundTrips()

        forgetting.release()
        eventually { first.join() }
        eventually { second.join() }

        f.assertEndedOnce(SessionEnd.SIGNED_OUT, SignOutNotice.SignedOutOffline("Example Phone 1"))
        assertEquals(SignOutNotice.SignedOutOffline("Example Phone 1"), notice)
    }

    @Test
    fun `A00_11 A01_6 unlocking while the session is given up adds no second end`() = raceTest { f ->
        f.signedInWithUnlocking()
        f.lock()
        val forgetting = f.sessionData.beforeWrite.holdNext()
        val givingUp = launch { f.session.signInWithPasswordInstead() }
        forgetting.awaitArrival()
        var result: UnlockResult? = null
        val unlocking = launch(start = CoroutineStart.UNDISPATCHED) { result = f.session.unlock() }
        f.awaitRoundTrips()
        assertNull("returned before the session had ended", result)

        forgetting.release()
        eventually { givingUp.join() }
        eventually { unlocking.join() }

        f.assertEndedOnce(SessionEnd.TOKEN_LOST, notice = null)
        assertEquals(UnlockResult.SIGNED_OUT, result)
    }

    @Test
    fun `A01_1 A01_2 nobody signs in while a session is being forgotten`() = raceTest { f ->
        f.signedInWithUnlocking()
        val forgetting = f.holdEndBy401()
        val signIns = f.server.requestsTo("POST", SIGN_IN).size
        val signingIn = launch(start = CoroutineStart.UNDISPATCHED) { f.signInAsSam() }
        f.awaitRoundTrips()
        assertEquals("sign-in requests during the end", signIns, f.server.requestsTo("POST", SIGN_IN).size)

        forgetting.release()
        eventually { signingIn.join() }

        f.assertSamIsSignedIn()
        assertEquals(listOf(SessionEnd.TOKEN_LOST), f.endedSessions)
    }

    @Test
    fun `A01_6 a step that fails stops neither the end nor the other steps, and surfaces`() = raceTest { f ->
        f.signedInWithUnlocking()
        f.server.on("DELETE", OWN_TOKEN, FakeServer.noContent())
        f.keys.failure = IllegalStateException("keystore")

        val failure = runCatching { f.session.signOut() }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)
        f.assertEndedOnce(SessionEnd.SIGNED_OUT, SignOutNotice.SignedOut)
        assertNull(f.session.bearerToken())
        assertNull(f.store.load())
        assertFalse(f.settings.current().unlockEnabled)
        f.keys.failure = null
        f.signInAsSam()
        f.assertSamIsSignedIn()
    }

    private suspend fun SessionFixture.holdEndBy401(): Hold {
        val forgetting = sessionData.beforeWrite.holdNext()
        server.on("GET", TOKENS, FakeServer.problem(401, "UNAUTHENTICATED"))
        listOwnTokens()
        return forgetting.also { it.awaitArrival() }
    }

    private fun SessionFixture.assertEndedOnce(end: SessionEnd, notice: SignOutNotice?) {
        assertEquals(listOf(end), endedSessions)
        assertEquals(SessionState.SignedOut(notice), session.state.value)
    }

    // --- signIn --------------------------------------------------------------------------------------------------

    @Test
    fun `A01_1 Q-SEC-3 a sign-in whose screen goes away while the server answers is stored and shown`() =
        signInAbandonedAt("POST", SIGN_IN)

    @Test
    fun `A01_1 Q-SEC-3 a sign-in whose screen goes away while the language is saved is stored and shown`() =
        signInAbandonedAt("PATCH", ME)

    @Test
    fun `A01_1 H6 a sign-in whose screen goes away while old tokens are revoked is stored and shown`() =
        signInAbandonedAt("DELETE", OLD_TOKEN)

    private fun signInAbandonedAt(method: String, path: String) = raceTest { f ->
        f.session.start()
        f.store.rememberOrphanedToken(OrphanedToken(f.address.value, 7, 41))
        f.prepareSignIn(ServerJson.me(language = "de"))
        f.server.on("DELETE", OLD_TOKEN, FakeServer.noContent())
        val answer = f.server.holdNext(method, path)
        val signingIn = launch { f.session.signIn(f.address, "alex", "secret") }
        answer.awaitArrival()

        signingIn.cancel()
        answer.release()
        eventually { signingIn.join() }

        f.awaitState { it is SessionState.UnlockOffer }
        assertEquals(TOKEN, f.session.bearerToken())
        assertEquals(42L, f.store.load()!!.tokenId)
        f.awaitOrphanedTokens(emptySet())
    }

    @Test
    fun `A01_1 H6 a slow revocation of old tokens does not hold up the sign-in`() = raceTest { f ->
        f.session.start()
        f.store.rememberOrphanedToken(OrphanedToken(f.address.value, 7, 41))
        f.prepareSignIn(ServerJson.me(language = "en"))
        val answer = f.server.holdNext("DELETE", OLD_TOKEN)

        eventually { f.session.signIn(f.address, "alex", "secret") }

        assertTrue(f.session.state.value is SessionState.UnlockOffer)
        assertEquals(42L, f.store.load()!!.tokenId)
        answer.awaitArrival()
        answer.release()
        f.awaitOrphanedTokens(emptySet())
    }

    @Test
    fun `A01_1 Q-SEC-3 a second sign-in while an abandoned one runs asks for no second token`() = raceTest { f ->
        f.session.start()
        f.prepareSignIn(ServerJson.me(language = "en"))
        val answer = f.server.holdNext("POST", SIGN_IN)
        val abandoned = launch { f.session.signIn(f.address, "alex", "secret") }
        answer.awaitArrival()
        abandoned.cancel()
        var result: SignInResult? = null
        val second = launch(start = CoroutineStart.UNDISPATCHED) { result = f.session.signIn(f.address, "alex", "secret") }
        f.awaitRoundTrips()

        answer.release()
        eventually { second.join() }

        assertEquals(SignInResult.AlreadySignedIn, result)
        assertEquals(1, f.server.requestsTo("POST", SIGN_IN).size)
        assertEquals(TOKEN, f.session.bearerToken())
        assertTrue(f.session.state.value is SessionState.UnlockOffer)
    }

    @Test
    fun `H2 H6 the token just received is not revoked although it is remembered`() = raceTest { f ->
        f.session.start()
        f.store.rememberOrphanedToken(OrphanedToken(f.address.value, 7, 41))
        f.server.on("DELETE", OLD_TOKEN, FakeServer.noContent())
        f.server.on("DELETE", OWN_TOKEN, FakeServer.noContent())
        f.prepareSignIn(ServerJson.me(language = "en"))
        f.keys.failure = java.security.ProviderException("broken")

        f.session.signIn(f.address, "alex", "secret")

        f.awaitOrphanedTokens(setOf(OrphanedToken(f.address.value, 7, 42)))
        assertTrue(f.server.requestsTo("DELETE", OWN_TOKEN).isEmpty())
    }

    // --- actions whose screen goes away --------------------------------------------------------------------------

    @Test
    fun `A01_6 A00_11 switching on whose screen goes away leaves token, setting and key in agreement`() = raceTest { f ->
        f.signedIn(ServerJson.me(language = "en"))
        f.abandonSwitching(to = true)

        assertEquals(KeyProtection.USER_AUTHENTICATION, f.store.load()!!.token.protection)
        assertTrue(f.settings.current().unlockEnabled)
        assertFalse(f.keys.hasKey(KeyProtection.DEVICE))
    }

    @Test
    fun `A01_6 A00_11 switching off whose screen goes away leaves token, setting and key in agreement`() = raceTest { f ->
        f.signedInWithUnlocking()
        f.abandonSwitching(to = false)

        assertEquals(KeyProtection.DEVICE, f.store.load()!!.token.protection)
        assertFalse(f.settings.current().unlockEnabled)
        assertFalse(f.keys.hasKey(KeyProtection.USER_AUTHENTICATION))
    }

    private suspend fun SessionFixture.abandonSwitching(to: Boolean) = coroutineScope {
        val storing = sessionData.afterWrite.holdNext()
        val switching = launch { session.setUnlockEnabled(to) }
        storing.awaitArrival()
        switching.cancel()
        storing.release()
        eventually { switching.join() }
    }

    @Test
    fun `A00_11 an unlock whose screen goes away halfway never leaves a token in memory behind the lock screen`() = raceTest { f ->
        f.signedInWithUnlocking()
        f.lock()
        f.returnToForeground()
        val opening = CompletableDeferred<Hold>()
        f.authenticator.whileShown = { opening.complete(f.settingsData.beforeRead.holdNext()) }
        val unlocking = launch { f.session.unlock() }
        val held = eventually { opening.await() }
        held.awaitArrival()

        unlocking.cancel()
        held.release()
        eventually { unlocking.join() }

        assertEquals(TOKEN, f.session.bearerToken())
        assertTrue(f.session.state.value is SessionState.SignedIn)
    }

    @Test
    fun `W01_3 a password change whose screen goes away is completed`() = raceTest { f ->
        f.signedInWithUnlocking()
        f.requirePasswordChange()
        f.server.on("PUT", PASSWORD, FakeServer.noContent())
        val answer = f.server.holdNext("PUT", PASSWORD)
        val changing = launch { f.session.changePassword("initial", "a new password") }
        answer.awaitArrival()

        changing.cancel()
        answer.release()
        eventually { changing.join() }

        assertTrue(f.session.state.value is SessionState.SignedIn)
    }

    // --- unlocking without a stored user -------------------------------------------------------------------------

    @Test
    fun `A00_11 unlocking without a stored user shows the user the server names`() = raceTest { f ->
        val answer = f.unlockWithoutStoredUser()
        answer.release()
        assertEquals("Alex Example", f.awaitState { it is SessionState.SignedIn }.displayName)
    }

    @Test
    fun `A00_11 unlocking without a stored user ends the session if the server names none, also if the screen goes away`() = raceTest { f ->
        f.server.on("GET", ME, FakeServer.problem(500, "INTERNAL_ERROR"))
        val answer = f.unlockWithoutStoredUser(abandon = true)
        answer.release()
        f.awaitState { it == SessionState.SignedOut(SignOutNotice.SessionEnded) }
        assertNull(f.session.bearerToken())
    }

    @Test
    fun `A00_11 locking while the user is read for the first time stays locked and keeps the session`() = raceTest { f ->
        lateinit var unlocking: Job
        val answer = f.unlockWithoutStoredUser { unlocking = it }
        f.goToBackground()

        answer.release()
        eventually { unlocking.join() }

        assertEquals(SessionState.Locked, f.session.state.value)
        assertNull(f.session.bearerToken())
        assertEquals(42L, f.store.load()!!.tokenId)
        assertTrue(f.endedSessions.isEmpty())
    }

    /** Locked, the user unknown on the device; unlocking then waits for `/me`, which is held. */
    private suspend fun SessionFixture.unlockWithoutStoredUser(abandon: Boolean = false, started: (Job) -> Unit = {}): Hold {
        signedInWithUnlocking()
        lock()
        returnToForeground()
        val stored = store.load()!!
        store.clear()
        store.save(StoredSession(stored.token, stored.tokenId, stored.tokenName, user = null))
        val answer = server.holdNext("GET", ME)
        val unlocking = scope.launch { session.unlock() }.also(started)
        answer.awaitArrival()
        assertEquals("nothing to show yet", SessionState.Locked, session.state.value)
        if (abandon) {
            unlocking.cancel()
        }
        return answer
    }

    // --- texts and requests of a session that is over -----------------------------------------------------------

    @Test
    fun `A00_5 A00_11 locking between two text requests asks for nothing more and stores nothing as signed in`() = raceTest { f ->
        f.signedInWithUnlocking()
        f.cache.awaitStored()
        f.texts.choose("de")
        f.lock()
        f.returnToForeground()
        val german = f.server.holdNext("GET", TEXTS_DE)
        f.session.unlock()
        german.awaitArrival()
        f.server.on("GET", TEXTS_EN, FakeServer.json(200, "{}", mapOf("ETag" to "\"anonymous\"")), always = true)
        val asked = f.server.requestsTo("GET", TEXTS_EN).size
        f.lock()

        german.release()
        f.awaitRoundTrips()

        assertEquals(asked, f.server.requestsTo("GET", TEXTS_EN).size)
        assertTrue(f.cache.bundles.values.none { it.entityTag == "\"anonymous\"" })
    }

    @Test
    fun `A01_2 A00_5 a language refused with 409 is not repeated with the next user's token`() = raceTest { f ->
        f.signedInWithUnlocking()
        f.server.on("PATCH", ME, FakeServer.problem(409, "CONCURRENT_MODIFICATION"))
        val answer = f.server.holdNext("PATCH", ME)
        val choice = launch { f.session.chooseLanguage("de") }
        answer.awaitArrival()
        f.signOutNow()
        f.signInAsSam()
        val sent = f.server.requestsTo("GET", ME).size + f.server.requestsTo("PATCH", ME).size

        answer.release()
        eventually { choice.join() }

        assertEquals(sent, f.server.requestsTo("GET", ME).size + f.server.requestsTo("PATCH", ME).size)
        f.assertSamIsSignedIn()
    }

    @Test
    fun `A01_2 A00_5 a language refused with 409 is not repeated after the user was read for the previous session`() = raceTest { f ->
        f.signedInWithUnlocking()
        f.server.on("PATCH", ME, FakeServer.problem(409, "CONCURRENT_MODIFICATION"))
        val reading = f.server.holdNext("GET", ME)
        val choice = launch { f.session.chooseLanguage("de") }
        reading.awaitArrival()
        f.signOutNow()
        f.signInAsSam()
        val sent = f.server.requestsTo("PATCH", ME).size

        reading.release()
        eventually { choice.join() }

        assertEquals(sent, f.server.requestsTo("PATCH", ME).size)
        f.assertSamIsSignedIn()
    }

    @Test
    fun `A01_2 A00_5 the language is not synchronised with the next user's token`() = raceTest { f ->
        f.signedInWithUnlocking()
        f.requirePasswordChange()
        f.server.on("PUT", PASSWORD, FakeServer.noContent())
        f.server.on("GET", ME, FakeServer.json(200, ServerJson.me(language = "de")))
        val answer = f.server.holdNext("GET", ME)
        val changing = launch { f.session.changePassword("initial", "a new password") }
        answer.awaitArrival()
        val reading = f.settingsData.beforeRead.holdNext()
        answer.release()
        reading.awaitArrival()
        f.signOutNow()
        f.signInAsSam()
        val sent = f.server.requestsTo("PATCH", ME).size

        reading.release()
        eventually { changing.join() }

        assertEquals(sent, f.server.requestsTo("PATCH", ME).size)
        f.assertSamIsSignedIn()
    }

    @Test
    fun `W01_3 A01_2 a password change of the previous user does not lift the one the next user must make`() = raceTest { f ->
        f.signedInWithUnlocking()
        f.requirePasswordChange()
        f.server.on("PUT", PASSWORD, FakeServer.noContent())
        val answer = f.server.holdNext("PUT", PASSWORD)
        val changing = launch { f.session.changePassword("initial", "a new password") }
        answer.awaitArrival()
        f.signOutNow()
        f.signInAsSam(mustChangePassword = true)
        val asked = f.server.requestsTo("GET", ME).size

        answer.release()
        eventually { changing.join() }

        assertEquals("the user is read with the next user's token", asked, f.server.requestsTo("GET", ME).size)
        val state = f.session.state.value
        assertTrue(state is SessionState.PasswordChangeRequired)
        assertEquals("Sam", state.displayName)
        assertTrue(f.store.load()!!.user!!.mustChangePassword)
    }

    @Test
    fun `W01_3 A01_6 a password change is not noted for the user signed in since`() = overtakenWrite(skip = 0)

    @Test
    fun `W01_3 A01_6 the user read after a password change is not stored for the user signed in since`() = overtakenWrite(skip = 1)

    /** Sam signs in while the password change of the previous user waits to write, after [skip] writes of it. */
    private fun overtakenWrite(skip: Int) = raceTest { f ->
        f.signedInWithUnlocking()
        f.requirePasswordChange()
        f.server.on("PUT", PASSWORD, FakeServer.noContent())
        val saving = f.sessionData.beforeWrite.holdNext(skip)
        val changing = launch { f.session.changePassword("initial", "a new password") }
        saving.awaitArrival()
        f.signOutNow()
        f.signInAsSam()

        saving.release()
        eventually { changing.join() }

        f.assertSamIsSignedIn()
    }

    @Test
    fun `A00_11 A01_2 giving up a session that has ended does not end the one signed in since`() = raceTest { f ->
        f.signedInWithUnlocking()
        f.lock()
        val reading = f.sessionData.beforeRead.holdNext()
        val late = launch { f.session.signInWithPasswordInstead() }
        reading.awaitArrival()
        f.session.signInWithPasswordInstead()
        f.signInAsSam()

        reading.release()
        eventually { late.join() }

        f.assertSamIsSignedIn()
    }

    @Test
    fun `A01_1 A01_2 an offer completed after the session ended does not delete the key of the next session`() = raceTest { f ->
        f.signedIn(ServerJson.me(language = "en"))
        val storing = f.settingsData.afterWrite.holdNext()
        val accepting = launch { f.session.acceptUnlockOffer() }
        storing.awaitArrival()
        f.rejectToken()
        f.signInAsSam()

        storing.release()
        eventually { accepting.join() }

        assertTrue(f.keys.hasKey(KeyProtection.DEVICE))
        f.assertSamIsSignedIn()
    }

    // --- password change required --------------------------------------------------------------------------------

    @Test
    fun `W01_3 an answer about the user does not take the required password change away`() = raceTest { f ->
        f.signedInWithUnlocking()
        val answer = f.server.holdNext("GET", ME)
        f.assertPasswordChangeStays(answer) { f.session.refreshUser() }
    }

    @Test
    fun `W01_3 A00_5 a language answer does not take the required password change away`() = raceTest { f ->
        f.signedInWithUnlocking()
        val answer = f.server.holdNext("PATCH", ME)
        f.assertPasswordChangeStays(answer) { f.session.chooseLanguage("de") }
    }

    @Test
    fun `W01_3 A01_1 an accepted offer does not take the required password change away`() = raceTest { f ->
        f.signedIn(ServerJson.me(language = "en"))
        val dialog = Hold()
        f.authenticator.whileShown = { dialog.suspendCaller() }
        f.assertPasswordChangeStays(dialog) { f.session.acceptUnlockOffer() }
        assertTrue(f.settings.current().unlockEnabled)
    }

    private suspend fun SessionFixture.assertPasswordChangeStays(held: Hold, action: suspend () -> Unit) = coroutineScope {
        val running = launch { action() }
        held.awaitArrival()
        requirePasswordChange()

        held.release()
        eventually { running.join() }

        assertTrue(session.state.value is SessionState.PasswordChangeRequired)
    }

    @Test
    fun `W01_3 a 403 for a request sent before the password change does not ask for it again`() = raceTest { f ->
        f.signedInWithUnlocking()
        f.server.on("GET", TOKENS, FakeServer.problem(403, "PASSWORD_CHANGE_REQUIRED"))
        val answer = f.server.holdNext("GET", TOKENS)
        val slow = launch { f.listOwnTokens() }
        answer.awaitArrival()
        f.requirePasswordChange()
        f.changePassword()
        // Subscribed after the session manager: what arrives here has been handled there.
        val reported = CompletableDeferred<Unit>()
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { f.events.flow.collect { reported.complete(Unit) } }

        answer.release()
        eventually { slow.join() }
        eventually { reported.await() }

        assertTrue(f.session.state.value is SessionState.SignedIn)
    }

    @Test
    fun `W01_3 the user as read before the password change does not ask for it again`() = raceTest { f ->
        f.signedInWithUnlocking()
        f.server.on("GET", ME, FakeServer.json(200, ServerJson.me(mustChangePassword = true, language = "en")))
        val answer = f.server.holdNext("GET", ME)
        val slow = launch { f.session.refreshUser() }
        answer.awaitArrival()
        f.requirePasswordChange()
        f.changePassword()

        answer.release()
        eventually { slow.join() }

        assertTrue(f.session.state.value is SessionState.SignedIn)
        assertFalse(f.store.load()!!.user!!.mustChangePassword)
    }

    @Test
    fun `W01_3 the change counts although the user cannot be read afterwards`() = raceTest { f ->
        f.signedIn(ServerJson.me(mustChangePassword = true, language = "en"))
        f.server.on("PUT", PASSWORD, FakeServer.noContent())
        f.server.on("GET", ME, FakeServer.problem(500, "INTERNAL_ERROR"))

        assertEquals(ApiResult.Success(Unit), f.session.changePassword("initial", "a new password"))

        assertTrue(f.session.state.value is SessionState.UnlockOffer)
        assertFalse(f.store.load()!!.user!!.mustChangePassword)
    }

    @Test
    fun `W01_3 A00_11 locked right after the change, unlocking without connection does not ask for it again`() = raceTest { f ->
        f.signedIn(ServerJson.me(mustChangePassword = true, language = "en"))
        assertTrue(f.session.setUnlockEnabled(true))
        f.setLockDelay(LockDelay.IMMEDIATELY)
        f.server.on("PUT", PASSWORD, FakeServer.noContent())
        f.server.on("GET", ME, FakeServer.problem(500, "INTERNAL_ERROR"), always = true)
        val answer = f.server.holdNext("GET", ME)
        val changing = launch { f.session.changePassword("initial", "a new password") }
        answer.awaitArrival()
        f.lock()
        answer.release()
        eventually { changing.join() }

        f.returnToForeground()
        f.session.unlock()

        assertTrue(f.session.state.value is SessionState.SignedIn)
    }

    @Test
    fun `W01_3 a change lifted by an administrator is noticed when the app returns`() = raceTest { f ->
        f.signedIn(ServerJson.me(language = "en"))
        f.session.declineUnlockOffer()
        f.requirePasswordChange()
        f.goToBackground()

        f.returnToForeground()

        f.awaitState { it is SessionState.SignedIn }
    }

    @Test
    fun `W01_3 A00_11 unlocking keeps the required change until the server takes it back`() = raceTest { f ->
        f.signedInWithUnlocking()
        f.requirePasswordChange()
        f.lock()
        f.returnToForeground()
        val answer = f.server.holdNext("GET", ME)

        f.session.unlock()

        answer.awaitArrival()
        assertTrue(f.session.state.value is SessionState.PasswordChangeRequired)
        answer.release()
        f.awaitState { it is SessionState.SignedIn }
    }

    private suspend fun SessionFixture.changePassword() {
        server.on("PUT", PASSWORD, FakeServer.noContent())
        assertTrue(session.changePassword("initial", "a new password") is ApiResult.Success)
        assertTrue(session.state.value is SessionState.SignedIn)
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

    /**
     * Several complete requests: a request that should not have been sent has reached the server meanwhile, also over a
     * new connection. Correct code passes whatever the speed; only a violation could be missed. It does not make a
     * launched coroutine run: start one that must have reached its waiting point `UNDISPATCHED`.
     */
    private suspend fun SessionFixture.awaitRoundTrips() = repeat(ROUND_TRIPS) {
        caller.call(authenticated = false) { apis.forServer(address).i18n.languages(page = 0, size = 1, sort = null) }
    }

    private suspend fun SessionFixture.signInAsSam(mustChangePassword: Boolean = false) {
        val sam = ServerJson.me(id = 8, username = "sam", displayName = "Sam", language = "en", mustChangePassword = mustChangePassword)
        prepareSignIn(sam, tokenId = 43, token = SAM_TOKEN)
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
        const val OLD_TOKEN = "$TOKENS/41"
        const val PASSWORD = "$ME/password"
        const val SIGN_IN = "/api/v1/auth/tokens"
        const val TEXTS_EN = "/api/v1/i18n/en"
        const val TEXTS_DE = "/api/v1/i18n/de"
        const val ROUND_TRIPS = 20
        const val TOKEN = "gms_secret"
        const val SAM_TOKEN = "gms_sam"
    }
}
