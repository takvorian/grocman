@file:OptIn(ExperimentalCoroutinesApi::class)

package de.tiktak.grocman.core.session

import kotlinx.coroutines.ExperimentalCoroutinesApi
import de.tiktak.grocman.core.network.ApiResult
import de.tiktak.grocman.core.network.SessionEvent
import de.tiktak.grocman.core.security.AppLock
import de.tiktak.grocman.core.security.KeyProtection
import de.tiktak.grocman.core.security.LockDelay
import de.tiktak.grocman.core.security.Permission
import de.tiktak.grocman.core.security.UnlockAvailability
import de.tiktak.grocman.core.storage.OrphanedToken
import de.tiktak.grocman.core.storage.TextBundleEntity
import de.tiktak.grocman.testing.FakeDeviceAuthenticator.Answer
import de.tiktak.grocman.testing.FakeServer
import de.tiktak.grocman.testing.ServerJson
import de.tiktak.grocman.testing.SessionFixture
import de.tiktak.grocman.testing.awaitCondition
import de.tiktak.grocman.testing.eventually
import de.tiktak.grocman.core.i18n.generated.TextKeys
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Test

/** A01.1, A01.2, A00.11, Q-SEC-3, Q-SEC-11, W01.3: the session of the app. */
class SessionManagerTest {

    private fun sessionTest(block: suspend TestScope.(SessionFixture) -> Unit) = runTest(UnconfinedTestDispatcher()) {
        SessionFixture(backgroundScope).use { block(it) }
    }

    @Test
    fun `A01_1 without a stored session the sign-in is shown`() = sessionTest { f ->
        f.session.start()
        assertEquals(SessionState.SignedOut(), f.session.state.value)
        assertNull(f.session.bearerToken())
    }

    @Test
    fun `A01_1 Q-SEC-3 sign-in stores the token encrypted and the address, then offers unlocking`() = sessionTest { f ->
        f.signedIn()

        val offer = f.session.state.value as SessionState.UnlockOffer
        assertEquals("Alex Example", offer.user.displayName)
        assertEquals(setOf(Permission.STOCK_READ), offer.user.permissions)
        assertEquals("gms_secret", f.session.bearerToken())
        assertEquals(f.address, f.settings.current().serverAddress)
        val stored = f.store.load()!!
        assertEquals(KeyProtection.DEVICE, stored.token.protection)
        assertEquals(42L, stored.tokenId)
        assertEquals("Example Phone 1", stored.tokenName)
        assertFalse(String(stored.token.ciphertext, Charsets.ISO_8859_1).contains("gms_secret"))
        val signIn = f.server.requestsTo("POST", "/api/v1/auth/tokens").single().body!!.utf8()
        assertTrue(signIn, signIn.contains("\"deviceName\":\"Example Phone 1\""))
    }

    @Test
    fun `A01_1 the chosen language is stored at the user after sign-in`() = sessionTest { f ->
        f.texts.choose("de")
        f.signedIn(ServerJson.me(language = "en"))

        val patch = f.server.requestsTo("PATCH", "/api/v1/me").single().body!!.utf8()
        assertTrue(patch, patch.contains("\"language\":\"de\"") && patch.contains("\"version\":3"))
        assertFalse(patch, patch.contains("displayName"))
    }

    @Test
    fun `A01_1 no PATCH when the user already has the language`() = sessionTest { f ->
        f.signedIn(ServerJson.me(language = "en"))
        assertTrue(f.server.requestsTo("PATCH", "/api/v1/me").isEmpty())
    }

    @Test
    fun `A00_11 without biometrics on the device no offer is made`() = sessionTest { f ->
        f.authenticator.availability = UnlockAvailability.NOT_SET_UP
        f.signedIn()
        assertTrue(f.session.state.value is SessionState.SignedIn)
        assertFalse(f.session.isUnlockAvailable())
    }

    @Test
    fun `A01_1 failed sign-ins store nothing`() = sessionTest { f ->
        f.session.start()
        f.server.on("POST", "/api/v1/auth/tokens", FakeServer.problem(401, "INVALID_CREDENTIALS"))
        f.server.on("POST", "/api/v1/auth/tokens", FakeServer.problem(429, "LOGIN_LOCKED", headers = mapOf("Retry-After" to "300")))
        f.server.on("POST", "/api/v1/auth/tokens", FakeServer.problem(404, "NOT_FOUND"))
        f.server.on("POST", "/api/v1/auth/tokens", FakeServer.json(404, "<html/>"))
        f.server.on("POST", "/api/v1/auth/tokens", FakeServer.problem(500, "INTERNAL_ERROR"))
        f.server.on("POST", "/api/v1/auth/tokens", FakeServer.json(200, "{}"))

        assertEquals(SignInResult.InvalidCredentials, f.session.signIn(f.address, "alex", "wrong"))
        assertEquals(SignInResult.LockedOut(300), f.session.signIn(f.address, "alex", "wrong"))
        assertEquals(404, (f.session.signIn(f.address, "alex", "wrong") as SignInResult.Failed).error.status)
        //.signIn(f.address, "alex", "wrong"))
        assertEquals(SignInResult.NotGrocman, f.session.signIn(f.address, "alex", "wrong"))
        assertEquals(500, (f.session.signIn(f.address, "alex", "wrong") as SignInResult.Failed).error.status)
        assertEquals(SignInResult.NotGrocman, f.session.signIn(f.address, "alex", "wrong"))
        // H5: a reverse proxy without the server behind it is "not reachable", not "no GrocMan server".
        listOf(502, 503, 504).forEach { status ->
            f.server.on("POST", "/api/v1/auth/tokens", FakeServer.json(status, "<html>Bad gateway</html>"))
            assertEquals("$status", SignInResult.Unreachable, f.session.signIn(f.address, "alex", "wrong"))
        }
        f.server.on("POST", "/api/v1/auth/tokens", FakeServer.json(500, "<html/>"))
        assertEquals(500, (f.session.signIn(f.address, "alex", "wrong") as SignInResult.Failed).error.status)
        val address = f.address
        f.server.close()
        assertEquals(SignInResult.Unreachable, f.session.signIn(address, "alex", "wrong"))

        assertNull(f.store.load())
        assertEquals(SessionState.SignedOut(), f.session.state.value)
    }

    @Test
    fun `W01_3 a pending password change opens only the password change, then the session continues`() = sessionTest { f ->
        val pending = ServerJson.me(mustChangePassword = true)
        f.prepareSignIn(pending)
        f.session.start()
        f.session.signIn(f.address, "alex", "initial")
        assertTrue(f.session.state.value is SessionState.PasswordChangeRequired)

        f.server.on("PUT", "/api/v1/me/password", FakeServer.noContent())
        f.server.on("GET", "/api/v1/me", FakeServer.json(200, ServerJson.me()))
        assertEquals(ApiResult.Success(Unit), f.session.changePassword("initial", "a new password"))

        assertTrue(f.session.state.value is SessionState.UnlockOffer)
        val body = f.server.requestsTo("PUT", "/api/v1/me/password").single().body!!.utf8()
        assertTrue(body.contains("\"currentPassword\":\"initial\"") && body.contains("\"newPassword\":\"a new password\""))
        assertEquals("Bearer gms_secret", f.server.requestsTo("PUT", "/api/v1/me/password").single().headers["Authorization"])
    }

    @Test
    fun `W01_3 a rejected password change keeps the screen`() = sessionTest { f ->
        f.prepareSignIn(ServerJson.me(mustChangePassword = true))
        f.session.start()
        f.session.signIn(f.address, "alex", "initial")
        f.server.on(
            "PUT",
            "/api/v1/me/password",
            FakeServer.problem(400, "VALIDATION_FAILED", errors = """[{"field":"currentPassword","code":"PASSWORD_WRONG","message":"Wrong"}]"""),
        )

        assertTrue(f.session.changePassword("x", "y") is ApiResult.Failure)
        assertTrue(f.session.state.value is SessionState.PasswordChangeRequired)
    }

    @Test
    fun `W01_3 a 403 PASSWORD_CHANGE_REQUIRED leads to the password change`() = sessionTest { f ->
        f.signedIn()
        f.session.declineUnlockOffer()

        f.events.emit(SessionEvent.PASSWORD_CHANGE_REQUIRED, token = "gms_secret")

        assertTrue((f.awaitState { it is SessionState.PasswordChangeRequired } as SessionState.PasswordChangeRequired).user.mustChangePassword)
    }

    @Test
    fun `A01_2 a 401 forgets the token, returns to sign-in and keeps the hook informed`() = sessionTest { f ->
        f.signedIn()
        f.session.declineUnlockOffer()
        f.server.on("GET", "/api/v1/me/tokens", FakeServer.problem(401, "UNAUTHENTICATED"))

        f.caller.call { f.apis.forServer(f.address).auth.listOwnTokens() }

        assertEquals(SessionState.SignedOut(SignOutNotice.SessionEnded), f.awaitState { it is SessionState.SignedOut })
        assertNull(f.session.bearerToken())
        assertNull(f.store.load())
        assertEquals(listOf(SessionEnd.TOKEN_LOST), f.endedSessions)
        assertEquals(f.address, f.settings.current().serverAddress)
    }

    @Test
    fun `A01_2 session events without a session are ignored`() = sessionTest { f ->
        f.session.start()
        f.events.emit(SessionEvent.TOKEN_REJECTED, token = null)
        f.events.emit(SessionEvent.PASSWORD_CHANGE_REQUIRED, token = null)
        assertEquals(SessionState.SignedOut(), f.session.state.value)
        assertTrue(f.endedSessions.isEmpty())
    }

    @Test
    fun `A01_1 sign-out revokes the device's token`() = sessionTest { f ->
        f.signedIn()
        f.server.on("DELETE", "/api/v1/me/tokens/42", FakeServer.noContent())

        assertEquals(SignOutNotice.SignedOut, f.session.signOut())

        assertEquals("Bearer gms_secret", f.server.requestsTo("DELETE", "/api/v1/me/tokens/42").single().headers["Authorization"])
        assertEquals(SessionState.SignedOut(SignOutNotice.SignedOut), f.session.state.value)
        assertNull(f.store.load())
        assertEquals(listOf(SessionEnd.SIGNED_OUT), f.endedSessions)
        assertFalse(f.keys.hasKey(KeyProtection.DEVICE))
    }

    @Test
    fun `A01_1 sign-out without connection still forgets the token and names it`() = sessionTest { f ->
        f.signedIn()
        f.server.on("DELETE", "/api/v1/me/tokens/42", FakeServer.problem(503, "UNAVAILABLE"))

        assertEquals(SignOutNotice.SignedOutOffline("Example Phone 1"), f.session.signOut())
        assertNull(f.store.load())
    }

    @Test
    fun `H6 a failed revocation at sign-out is remembered and done at the next sign-in of that user`() = sessionTest { f ->
        f.signedIn()
        f.server.on("DELETE", "/api/v1/me/tokens/42", FakeServer.problem(503, "UNAVAILABLE"))
        f.session.signOut()
        assertEquals(setOf(OrphanedToken(f.address.value, 7, 42)), f.store.orphanedTokens())

        f.prepareSignIn(tokenId = 43)
        f.server.on("DELETE", "/api/v1/me/tokens/42", FakeServer.noContent())
        f.session.signIn(f.address, "alex", "secret")

        f.awaitOrphanedTokens(emptySet())
        assertEquals(2, f.server.requestsTo("DELETE", "/api/v1/me/tokens/42").size)
    }

    @Test
    fun `H6 another user or another server never revokes a remembered token, a 404 there proves nothing`() = sessionTest { f ->
        f.signedIn()
        f.server.on("DELETE", "/api/v1/me/tokens/42", FakeServer.problem(503, "UNAVAILABLE"))
        f.session.signOut()
        val elsewhere = OrphanedToken("https://grocman.example.org", 7, 41)
        f.store.clear(elsewhere)
        // A token of Sam's own: once it is dropped, the revocations of the sign-in are over.
        f.store.rememberOrphanedToken(OrphanedToken(f.address.value, 8, 40))
        f.server.on("DELETE", "/api/v1/me/tokens/40", FakeServer.noContent())

        f.prepareSignIn(me = ServerJson.me(id = 8, username = "sam"), tokenId = 44)
        f.server.on("DELETE", "/api/v1/me/tokens/42", FakeServer.notFound(), always = true)
        f.session.signIn(f.address, "sam", "secret")

        f.awaitOrphanedTokens(setOf(OrphanedToken(f.address.value, 7, 42), elsewhere))
        assertEquals(1, f.server.requestsTo("DELETE", "/api/v1/me/tokens/42").size)
        assertTrue(f.server.requestsTo("DELETE", "/api/v1/me/tokens/41").isEmpty())
    }

    @Test
    fun `H6 sign-out while locked forgets the token locally, remembers it and does not blame the server`() = sessionTest { f ->
        f.signedIn()
        f.session.acceptUnlockOffer()
        val next = f.restarted(backgroundScope)
        next.session.start()
        assertEquals(SessionState.Locked, next.session.state.value)

        assertEquals(SignOutNotice.SignedOutLocked("Example Phone 1"), next.session.signOut())

        assertTrue(f.server.requestsTo("DELETE", "/api/v1/me/tokens/42").isEmpty())
        assertNull(next.store.load())
        assertEquals(setOf(OrphanedToken(f.address.value, 7, 42)), next.store.orphanedTokens())
    }

    @Test
    fun `H7 sign-out drops the texts loaded signed in, the sign-in texts stay`() = sessionTest { f ->
        f.signedIn()
        f.cache.awaitStored()
        f.cache.replace(TextBundleEntity("en", f.address.value, "\"x\"", true), mapOf("android.nav.start" to "Home", "android.login.intro" to "Hi"))
        f.server.on("DELETE", "/api/v1/me/tokens/42", FakeServer.noContent())

        f.session.signOut()

        assertEquals(mapOf("android.login.intro" to "Hi"), f.cache.textsOf("en"))
    }

    @Test
    fun `A01_1 a token the server no longer knows counts as revoked`() = sessionTest { f ->
        f.signedIn()
        f.server.on("DELETE", "/api/v1/me/tokens/42", FakeServer.problem(404, "NOT_FOUND"))
        assertEquals(SignOutNotice.SignedOut, f.session.signOut())
    }

    @Test
    fun `A00_11 unlocking enabled the token is sealed with the unlock key and the device key is deleted`() = sessionTest { f ->
        f.signedIn()

        assertTrue(f.session.acceptUnlockOffer())

        assertTrue(f.session.state.value is SessionState.SignedIn)
        assertEquals(KeyProtection.USER_AUTHENTICATION, f.store.load()!!.token.protection)
        assertTrue(f.settings.current().unlockEnabled)
        assertFalse(f.keys.hasKey(KeyProtection.DEVICE))
        // The dialog is titled in the chosen language; the key is shown because the test texts lack it.
        assertEquals("android.unlock.setup.title", f.authenticator.prompts.single().title)
    }

    @Test
    fun `A00_11 a dismissed setup dialog stays on the offer`() = sessionTest { f ->
        f.signedIn()
        f.authenticator.nextOutcome = Answer.CANCEL

        assertFalse(f.session.acceptUnlockOffer())

        assertTrue(f.session.state.value is SessionState.UnlockOffer)
        assertFalse(f.settings.current().unlockEnabled)
        assertFalse(f.session.acceptUnlockOffer().also { f.session.declineUnlockOffer() })
        assertFalse(f.session.acceptUnlockOffer())
    }

    @Test
    fun `A00_11 switching unlocking off returns to the device key`() = sessionTest { f ->
        f.signedIn()
        f.session.acceptUnlockOffer()

        assertTrue(f.session.setUnlockEnabled(false))

        assertEquals(KeyProtection.DEVICE, f.store.load()!!.token.protection)
        assertFalse(f.settings.current().unlockEnabled)
        assertFalse(f.keys.hasKey(KeyProtection.USER_AUTHENTICATION))
    }

    @Test
    fun `A00_11 without a session unlocking cannot be switched on`() = sessionTest { f ->
        f.session.start()
        assertFalse(f.session.setUnlockEnabled(true))
    }

    @Test
    fun `A00_11 the app starts locked and opens with the dialog`() = sessionTest { f ->
        f.signedIn()
        f.session.acceptUnlockOffer()
        val next = f.restarted(backgroundScope)

        next.session.start()
        assertEquals(SessionState.Locked, next.session.state.value)
        assertNull(next.session.bearerToken())

        assertEquals(UnlockResult.UNLOCKED, next.session.unlock())
        assertTrue(next.session.state.value is SessionState.SignedIn)
        assertEquals("gms_secret", next.session.bearerToken())
    }

    @Test
    fun `F1 Q-I18N-3 A00_5 after unlocking the server texts are reloaded signed in`() = runTest(UnconfinedTestDispatcher()) {
        // The first process signs in, caches the signed-in texts and ends: nothing of it keeps running.
        val firstProcess = CoroutineScope(coroutineContext + Job())
        val first = SessionFixture(firstProcess)
        first.signedIn()
        first.session.acceptUnlockOffer()
        // Its own text load has ended (it wrote its answer) before the process ends.
        first.cache.awaitStored()
        firstProcess.cancel()
        // What the first process left in the cache: signed-in texts (written after its end, so no late answer of it
        // can overwrite them).
        first.cache.replace(TextBundleEntity("en", first.address.value, "\"v1\"", true), mapOf("android.nav.start" to "Cached"))
        first.restarted(backgroundScope).use { next ->
            next.server.on("GET", "/api/v1/i18n/en", FakeServer.json(200, ServerJson.texts("android.nav.start" to "Changed"), mapOf("ETag" to "\"v2\"")), always = true)
            next.session.start()
            assertEquals(SessionState.Locked, next.session.state.value)
            awaitCondition { next.texts.texts.value[TextKeys.ANDROID_NAV_START] == "Cached" }
            val before = next.server.requestsTo("GET", "/api/v1/i18n/en").size

            next.session.unlock()

            awaitCondition { next.texts.texts.value[TextKeys.ANDROID_NAV_START] == "Changed" }
            val reload = next.server.requestsTo("GET", "/api/v1/i18n/en").drop(before)
            assertTrue(reload.any { it.headers["Authorization"] == "Bearer gms_secret" })
        }
    }

    @Test
    fun `A01_1 with unlocking off the app starts signed in, also without connection`() = sessionTest { f ->
        f.signedIn()
        f.session.declineUnlockOffer()
        val next = f.restarted(backgroundScope)
        val address = f.address
        f.server.close()

        next.session.start()

        assertEquals("Alex Example", (next.session.state.value as SessionState.SignedIn).user.displayName)
        assertEquals(address, next.settings.current().serverAddress)
    }

    @Test
    fun `A01_1 at start the user is refreshed`() = sessionTest { f ->
        f.signedIn()
        f.session.declineUnlockOffer()
        val next = f.restarted(backgroundScope)
        f.server.on("GET", "/api/v1/me", FakeServer.json(200, ServerJson.me(displayName = "Alex Renamed")))

        next.session.start()

        next.awaitState { (it as? SessionState.SignedIn)?.user?.displayName == "Alex Renamed" }
        assertEquals("Alex Renamed", next.store.load()!!.user!!.displayName)
    }

    @Test
    fun `H2 Q-SEC-11 a keystore failure at sign-in keeps the session in memory only, without unlocking and with a notice`() = sessionTest { f ->
        f.keys.failure = java.security.ProviderException("broken")

        f.signedIn()

        val state = f.session.state.value as SessionState.SignedIn
        assertEquals(SessionNotice.TOKEN_NOT_STORED, state.notice)
        assertEquals("gms_secret", f.session.bearerToken())
        assertNull(f.store.load())
        // Also once the keystore works again: there is no stored token to protect.
        f.keys.failure = null
        assertFalse(f.session.setUnlockEnabled(true))
        assertTrue(f.authenticator.prompts.isEmpty())
        assertFalse(f.settings.current().unlockEnabled)
        f.server.on("DELETE", "/api/v1/me/tokens/42", FakeServer.noContent())
        assertEquals(SignOutNotice.SignedOut, f.session.signOut())
        assertEquals(1, f.server.requestsTo("DELETE", "/api/v1/me/tokens/42").size)
        assertEquals(SessionState.SignedOut(SignOutNotice.SignedOut), f.session.state.value)
    }

    @Test
    fun `H2 H6 a token that could not be stored is revoked by the next sign-in of that user after the process ended`() = sessionTest { f ->
        f.keys.failure = java.security.ProviderException("broken")
        f.signedIn()
        assertEquals(SessionNotice.TOKEN_NOT_STORED, (f.session.state.value as SessionState.SignedIn).notice)
        f.keys.failure = null
        val next = f.restarted(backgroundScope)
        next.session.start()
        assertEquals(SessionState.SignedOut(), next.session.state.value)
        next.server.on("DELETE", "/api/v1/me/tokens/42", FakeServer.noContent())

        next.prepareSignIn(tokenId = 43)
        next.session.signIn(next.address, "alex", "secret")

        next.awaitOrphanedTokens(emptySet())
        assertEquals(1, next.server.requestsTo("DELETE", "/api/v1/me/tokens/42").size)
    }

    @Test
    fun `H2 H6 a successful sign-out drops the entry of a token that could not be stored`() = sessionTest { f ->
        f.keys.failure = java.security.ProviderException("broken")
        f.signedIn()
        assertEquals(1, f.store.orphanedTokens().size)
        f.server.on("DELETE", "/api/v1/me/tokens/42", FakeServer.noContent())

        assertEquals(SignOutNotice.SignedOut, f.session.signOut())

        assertEquals(emptySet<OrphanedToken>(), f.store.orphanedTokens())
    }

    @Test
    fun `H2 Q-SEC-11 a keystore failure at start leads to sign-in, not to a crash or a loop`() = sessionTest { f ->
        f.signedIn()
        f.session.acceptUnlockOffer()
        val next = f.restarted(backgroundScope)
        next.session.start()
        next.keys.failure = java.security.KeyStoreException("broken")

        assertEquals(UnlockResult.SIGNED_OUT, next.session.unlock())
        assertEquals(SessionState.SignedOut(SignOutNotice.KeyInvalidated), next.session.state.value)
        assertNull(next.store.load())
    }

    @Test
    fun `A00_11 a dismissed dialog stays locked`() = sessionTest { f ->
        f.signedIn()
        f.session.acceptUnlockOffer()
        val next = f.restarted(backgroundScope)
        next.session.start()
        next.authenticator.nextOutcome = Answer.CANCEL

        assertEquals(UnlockResult.CANCELLED, next.session.unlock())
        assertEquals(SessionState.Locked, next.session.state.value)
    }

    @Test
    fun `A00_11 a new fingerprint invalidates the key and requires the password, the lost token is revoked later`() = sessionTest { f ->
        f.signedIn()
        f.session.acceptUnlockOffer()
        val next = f.restarted(backgroundScope)
        next.session.start()
        next.keys.invalidate(KeyProtection.USER_AUTHENTICATION)

        assertEquals(UnlockResult.SIGNED_OUT, next.session.unlock())

        assertEquals(SessionState.SignedOut(SignOutNotice.KeyInvalidated), next.session.state.value)
        assertEquals(setOf(OrphanedToken(f.address.value, 7, 42)), next.store.orphanedTokens())
        assertEquals(listOf(SessionEnd.TOKEN_LOST), next.endedSessions)

        next.prepareSignIn(tokenId = 43)
        next.server.on("DELETE", "/api/v1/me/tokens/42", FakeServer.noContent())
        next.session.signIn(next.address, "alex", "secret")
        next.awaitOrphanedTokens(emptySet())
        assertEquals(1, next.server.requestsTo("DELETE", "/api/v1/me/tokens/42").size)
    }

    @Test
    fun `A00_11 sign in with the password instead of unlocking`() = sessionTest { f ->
        f.signedIn()
        f.session.acceptUnlockOffer()
        val next = f.restarted(backgroundScope)
        next.session.start()

        next.session.signInWithPasswordInstead()

        assertEquals(SessionState.SignedOut(null), next.session.state.value)
        assertEquals(setOf(OrphanedToken(f.address.value, 7, 42)), next.store.orphanedTokens())
        assertFalse(next.settings.current().unlockEnabled)
    }

    @Test
    fun `A00_11 the negative button of the dialog means sign in with the password`() = sessionTest { f ->
        f.signedIn()
        f.session.acceptUnlockOffer()
        val next = f.restarted(backgroundScope)
        next.session.start()
        next.authenticator.nextOutcome = Answer.USE_PASSWORD

        assertEquals(UnlockResult.SIGNED_OUT, next.session.unlock())
        assertEquals(SessionState.SignedOut(null), next.session.state.value)
    }

    @Test
    fun `A00_11 unlocking without a stored session returns to sign-in`() = sessionTest { f ->
        f.session.start()
        assertEquals(UnlockResult.SIGNED_OUT, f.session.unlock())
        assertEquals(SessionState.SignedOut(SignOutNotice.SessionEnded), f.session.state.value)
    }

    @Test
    fun `H4 A00_11 with the delay immediately the token leaves memory when the app goes to the background`() = sessionTest { f ->
        f.signedIn()
        f.session.acceptUnlockOffer()
        f.setLockDelay(LockDelay.IMMEDIATELY)

        f.goToBackground()

        assertEquals(SessionState.Locked, f.awaitState { it == SessionState.Locked })
        assertNull(f.session.bearerToken())
    }

    @Test
    fun `N3 A00_11 the background phase caused by the PIN screen does not lock again, also with the delay immediately`() = sessionTest { f ->
        f.signedIn()
        f.authenticator.whileShown = { f.goToBackground() }
        assertTrue(f.session.acceptUnlockOffer())
        f.returnToForeground()
        assertEquals("gms_secret", f.session.bearerToken())
        f.authenticator.whileShown = {}
        f.setLockDelay(LockDelay.IMMEDIATELY)
        f.goToBackground()
        f.awaitState { it == SessionState.Locked }
        f.returnToForeground()

        // The credential screen sends the app to the background; the answer arrives before the return.
        f.authenticator.whileShown = { f.goToBackground() }
        assertEquals(UnlockResult.UNLOCKED, f.session.unlock())
        f.returnToForeground()

        assertTrue(f.session.state.value is SessionState.SignedIn)
        assertEquals("gms_secret", f.session.bearerToken())
        // A later, real absence locks again as before.
        f.authenticator.whileShown = {}
        f.goToBackground()
        assertEquals(SessionState.Locked, f.awaitState { it == SessionState.Locked })
    }

    @Test
    fun `H4 A00_11 the token leaves memory once the delay has passed in the background, before the return`() = sessionTest { f ->
        f.signedIn()
        f.session.acceptUnlockOffer()
        f.goToBackground()
        f.clock.awaitSleepers(1)
        f.clock.now += LockDelay.FIVE_MINUTES.millis - 1
        f.clock.awaitSettled()
        f.clock.awaitSleepers(1)
        assertEquals("gms_secret", f.session.bearerToken())

        f.clock.now += 1

        assertEquals(SessionState.Locked, f.awaitState { it == SessionState.Locked })
        assertNull(f.session.bearerToken())
    }

    @Test
    fun `H4 A00_11 a return within the delay stops the timer, and a screen keeping the app unlocked prevents it`() = sessionTest { f ->
        f.signedIn()
        f.session.acceptUnlockOffer()
        f.goToBackground()
        f.clock.awaitSleepers(1)
        f.clock.advanceMinutes(4)
        f.returnToForeground()
        f.clock.awaitSleepers(0)
        f.clock.advanceMinutes(10)
        assertEquals("gms_secret", f.session.bearerToken())

        val claim = f.session.keepUnlocked()
        f.setLockDelay(LockDelay.IMMEDIATELY)
        f.goToBackground()
        assertEquals("gms_secret", f.session.bearerToken())
        f.returnToForeground()
        f.setLockDelay(LockDelay.ONE_MINUTE)
        f.goToBackground()
        f.clock.awaitSleepers(1)
        f.clock.advanceMinutes(30)
        f.clock.awaitSleepers(0)
        assertEquals("gms_secret", f.session.bearerToken())
        claim.release()
    }

    @Test
    fun `A00_11 immediately chosen right before leaving locks as soon as the choice arrives in the background`() = sessionTest { f ->
        f.leaveBeforeTheChoiceArrives(LockDelay.IMMEDIATELY)
        assertEquals("gms_secret", f.session.bearerToken())

        f.settingsData.deliveryOpen.value = true

        f.awaitState { it == SessionState.Locked }
        assertNull(f.session.bearerToken())
    }

    @Test
    fun `A00_11 a shorter delay arriving in the background counts from leaving`() = sessionTest { f ->
        f.leaveBeforeTheChoiceArrives(LockDelay.ONE_MINUTE)
        f.clock.now += 40_000L
        f.settingsData.deliveryOpen.value = true
        f.settingsData.awaitDelivered()
        f.clock.awaitSleepers(1)
        f.clock.now += 19_999L
        f.clock.awaitSettled()
        f.clock.awaitSleepers(1)
        assertEquals("gms_secret", f.session.bearerToken())

        f.clock.now += 1

        f.awaitState { it == SessionState.Locked }
        assertNull(f.session.bearerToken())
    }

    @Test
    fun `A00_11 a choice arriving only after the return applies from the next absence on`() = sessionTest { f ->
        f.leaveBeforeTheChoiceArrives(LockDelay.IMMEDIATELY)
        f.visibility.foreground()
        f.visibility.awaitHandled()

        f.settingsData.deliveryOpen.value = true
        f.settingsData.awaitDelivered()

        assertTrue(f.session.state.value is SessionState.SignedIn)
        f.goToBackground()
        assertEquals(SessionState.Locked, f.session.state.value)
    }

    @Test
    fun `A01_6 A00_11 unlocking switched on in the instant of leaving locks after the delay since leaving`() = sessionTest { f ->
        f.signedIn()
        f.session.declineUnlockOffer()
        f.setLockDelay(LockDelay.ONE_MINUTE)
        val storing = f.sessionData.afterWrite.holdNext()
        val switching = launch { f.session.setUnlockEnabled(true) }
        storing.awaitArrival()
        f.goToBackground()
        f.clock.now += 40_000L
        storing.release()
        eventually { switching.join() }
        f.settingsData.awaitDelivered()
        f.clock.awaitSleepers(1)
        assertEquals("gms_secret", f.session.bearerToken())

        f.clock.now += 20_000L

        f.awaitState { it == SessionState.Locked }
        assertNull(f.session.bearerToken())
    }

    /** Unlocking on with 15 minutes; [delay] is stored, but the session manager has not got it when the app leaves. */
    private suspend fun SessionFixture.leaveBeforeTheChoiceArrives(delay: LockDelay) {
        signedIn()
        assertTrue(session.acceptUnlockOffer())
        setLockDelay(LockDelay.FIFTEEN_MINUTES)
        settingsData.deliveryOpen.value = false
        settings.setLockDelay(delay)
        visibility.background()
        visibility.awaitHandled()
    }

    @Test
    fun `N3 A01_6 unlocking switched on through the PIN screen does not ask again at the return, also with immediately`() = sessionTest { f ->
        f.signedIn()
        f.session.declineUnlockOffer()
        f.setLockDelay(LockDelay.IMMEDIATELY)
        f.authenticator.whileShown = { f.goToBackground() }
        assertTrue(f.session.setUnlockEnabled(true))
        f.settingsData.awaitDelivered()
        assertEquals("gms_secret", f.session.bearerToken())

        f.returnToForeground()

        assertTrue(f.session.state.value is SessionState.SignedIn)
        // The next absence has no grace.
        f.goToBackground()
        assertEquals(SessionState.Locked, f.session.state.value)
    }

    @Test
    fun `N3 A00_11 unlocked behind the PIN screen and left without returning the app locks again`() = sessionTest { f ->
        f.signedIn()
        f.session.acceptUnlockOffer()
        f.setLockDelay(LockDelay.IMMEDIATELY)
        f.goToBackground()
        f.returnToForeground()
        f.authenticator.whileShown = { f.goToBackground() }
        assertEquals(UnlockResult.UNLOCKED, f.session.unlock())
        f.clock.awaitSleepers(1)
        f.clock.now += AppLock.RETURN_GRACE_MILLIS - 1
        f.clock.awaitSettled()
        f.clock.awaitSleepers(1)
        assertEquals("gms_secret", f.session.bearerToken())

        f.clock.now += 1

        f.awaitState { it == SessionState.Locked }
        assertNull(f.session.bearerToken())
    }

    @Test
    fun `A00_11 the app locks again after the background time`() = sessionTest { f ->
        f.signedIn()
        f.session.acceptUnlockOffer()
        f.setLockDelay(LockDelay.ONE_MINUTE)

        f.goToBackground()
        f.clock.advanceMinutes(1)
        f.returnToForeground()

        assertEquals(SessionState.Locked, f.awaitState { it == SessionState.Locked })
        assertNull(f.session.bearerToken())
    }

    @Test
    fun `A00_11 a short absence does not lock`() = sessionTest { f ->
        f.signedIn()
        f.session.acceptUnlockOffer()

        f.goToBackground()
        f.clock.advanceMinutes(4)
        f.returnToForeground()

        assertTrue(f.session.state.value is SessionState.SignedIn)
        assertEquals("gms_secret", f.session.bearerToken())
    }

    @Test
    fun `A00_11 a screen keeping the app unlocked prevents the re-lock`() = sessionTest { f ->
        f.signedIn()
        f.session.acceptUnlockOffer()
        val claim = f.session.keepUnlocked()

        f.goToBackground()
        f.clock.advanceMinutes(30)
        f.returnToForeground()
        assertTrue(f.session.state.value is SessionState.SignedIn)

        claim.release()
        f.goToBackground()
        f.clock.advanceMinutes(30)
        f.returnToForeground()
        assertEquals(SessionState.Locked, f.awaitState { it == SessionState.Locked })
    }

    @Test
    fun `A00_5 a language chosen while signed in is stored at the user`() = sessionTest { f ->
        f.signedIn(ServerJson.me(language = "en"))
        f.session.declineUnlockOffer()
        f.server.on("PATCH", "/api/v1/me", FakeServer.json(200, ServerJson.me(language = "de", version = 4)))

        assertTrue(f.session.chooseLanguage("de"))

        assertEquals("de", (f.session.state.value as SessionState.SignedIn).user.language)
        assertEquals(4L, f.store.load()!!.user!!.version)
        assertEquals("de", f.settings.current().language)
    }

    @Test
    fun `A00_5 a concurrent change of the user is retried once with the new version`() = sessionTest { f ->
        f.signedIn(ServerJson.me(language = "en"))
        f.session.declineUnlockOffer()
        f.server.on("PATCH", "/api/v1/me", FakeServer.problem(409, "CONCURRENT_MODIFICATION"))
        f.server.on("GET", "/api/v1/me", FakeServer.json(200, ServerJson.me(language = "en", version = 9)))
        f.server.on("PATCH", "/api/v1/me", FakeServer.json(200, ServerJson.me(language = "de", version = 10)))

        assertTrue(f.session.chooseLanguage("de"))

        assertTrue(f.server.requestsTo("PATCH", "/api/v1/me").last().body!!.utf8().contains("\"version\":9"))
    }

    @Test
    fun `A00_5 the language stays on the device when the server cannot store it`() = sessionTest { f ->
        f.signedIn(ServerJson.me(language = "en"))
        f.session.declineUnlockOffer()
        f.server.on("PATCH", "/api/v1/me", FakeServer.problem(400, "VALIDATION_FAILED"))

        assertFalse(f.session.chooseLanguage("de"))
        assertEquals("de", f.settings.current().language)
    }

    @Test
    fun `A00_5 before sign-in the language is only stored on the device`() = sessionTest { f ->
        f.session.start()
        assertTrue(f.session.chooseLanguage("de"))
        assertEquals("de", f.settings.current().language)
        assertTrue(f.server.requests.isEmpty())
    }

    @Test
    fun `start runs once`() = sessionTest { f ->
        f.signedIn()
        f.session.start()
        assertTrue(f.session.state.value is SessionState.UnlockOffer)
    }

    @Test
    fun `refreshUser without connection keeps the user`() = sessionTest { f ->
        f.signedIn()
        f.session.declineUnlockOffer()
        f.server.close()
        f.session.refreshUser()
        assertEquals("Alex Example", (f.session.state.value as SessionState.SignedIn).user.displayName)
    }
}
