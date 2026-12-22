@file:OptIn(ExperimentalCoroutinesApi::class)

package de.tiktak.grocman.feature.login

import kotlinx.coroutines.ExperimentalCoroutinesApi
import de.tiktak.grocman.testing.eventually
import de.tiktak.grocman.testing.awaitCondition
import de.tiktak.grocman.core.i18n.generated.TextKeys
import de.tiktak.grocman.core.session.SessionState
import de.tiktak.grocman.core.ui.UiMessage
import de.tiktak.grocman.testing.FakeServer
import de.tiktak.grocman.testing.MainDispatcherRule
import de.tiktak.grocman.testing.ServerJson
import de.tiktak.grocman.testing.SessionFixture
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** A01.1 / W01.2 / Q-SEC-4: the sign-in screen's logic. */
class SignInViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    private fun signInTest(block: suspend TestScope.(SessionFixture, SignInViewModel) -> Unit) = runTest(main.dispatcher) {
        SessionFixture(backgroundScope).use { f ->
            f.session.start()
            block(f, main.owned(SignInViewModel(f.session, f.texts, f.settings)))
        }
    }

    private fun SignInViewModel.fill(address: String, username: String = "alex", password: String = "secret") {
        onAddressChange(address)
        onUsernameChange(username)
        onPasswordChange(password)
    }

    @Test
    fun `A01_1 empty fields are required`() = signInTest { _, vm ->
        vm.submit()
        val required = UiMessage.of(TextKeys.ANDROID_LOGIN_ERROR_REQUIRED)
        assertEquals(required, vm.state.value.addressError)
        assertEquals(required, vm.state.value.usernameError)
        assertEquals(required, vm.state.value.passwordError)
    }

    @Test
    fun `A01_1 an invalid address is reported at the field`() = signInTest { _, vm ->
        vm.fill("ftp://example.org")
        vm.submit()
        assertEquals(UiMessage.of(TextKeys.ANDROID_LOGIN_ERROR_ADDRESS_INVALID), vm.state.value.addressError)
        assertNull(vm.state.value.usernameError)
    }

    @Test
    fun `A01_1 addresses without https get the note`() = signInTest { _, vm ->
        vm.onAddressChange("http://192.0.2.10:8080")
        assertTrue(vm.state.value.showInsecureNote)
        vm.onAddressChange("grocman.example.org")
        assertFalse(vm.state.value.showInsecureNote)
        vm.onAddressChange("not an address")
        assertFalse(vm.state.value.showInsecureNote)
    }

    @Test
    fun `A01_1 a successful sign-in clears the password`() = signInTest { f, vm ->
        f.prepareSignIn()
        vm.fill(f.address.value, username = "  alex ")
        vm.submit()

        f.awaitState { it is SessionState.UnlockOffer }
        // The session reaches the offer before submit() resumes and clears the form: wait for that, then check.
        awaitCondition { !vm.state.value.busy }
        assertEquals("", vm.state.value.password)
        assertTrue(f.server.requestsTo("POST", "/api/v1/auth/tokens").single().body!!.utf8().contains("\"username\":\"alex\""))
    }

    @Test
    fun `A01_6 a typed password is forgotten when a session begins without it`() = signInTest { f, vm ->
        vm.fill(f.address.value, password = "typed")

        f.signedIn()

        assertEquals("", eventually { vm.state.first { it.password.isEmpty() } }.password)
    }

    @Test
    fun `W01_2 wrong credentials do not say which part was wrong`() = signInTest { f, vm ->
        f.server.on("POST", "/api/v1/auth/tokens", FakeServer.problem(401, "INVALID_CREDENTIALS"))
        vm.fill(f.address.value)
        vm.submit()

        val state = eventually { vm.state.first { it.error != null } }
        assertEquals(UiMessage.of(TextKeys.ANDROID_LOGIN_ERROR_INVALID_CREDENTIALS), state.error)
        assertNull(state.usernameError)
        assertNull(state.passwordError)
        assertEquals("secret", state.password)
    }

    @Test
    fun `Q-SEC-4 the lock-out shows the waiting time in minutes`() = signInTest { f, vm ->
        f.server.on("POST", "/api/v1/auth/tokens", FakeServer.problem(429, "LOGIN_LOCKED", headers = mapOf("Retry-After" to "299")))
        vm.fill(f.address.value)
        vm.submit()

        assertEquals(UiMessage.of(TextKeys.ANDROID_LOGIN_ERROR_LOCKED, "5"), eventually { vm.state.first { it.error != null } }.error)
    }

    @Test
    fun `A01_1 other answers name the address or the status`() = signInTest { f, vm ->
        val address = f.address.value
        f.server.on("POST", "/api/v1/auth/tokens", FakeServer.json(404, "<html/>"))
        f.server.on("POST", "/api/v1/auth/tokens", FakeServer.problem(500, "INTERNAL_ERROR"))
        vm.fill(address)

        vm.submit()
        assertEquals(UiMessage.of(TextKeys.ANDROID_LOGIN_ERROR_NOT_GROCMAN, address), eventually { vm.state.first { it.error != null } }.error)
        vm.onPasswordChange("again")
        vm.submit()
        // H8: other errors go through ApiErrorMessages: the server's detail, else the status in a sign-in text.
        assertEquals(UiMessage.server("detail of INTERNAL_ERROR"), eventually { vm.state.first { it.error != null } }.error)
        f.server.on("POST", "/api/v1/auth/tokens", FakeServer.json(500, "<html/>"))
        vm.onPasswordChange("again2")
        vm.submit()
        assertEquals(UiMessage.of(TextKeys.ANDROID_LOGIN_ERROR_UNEXPECTED, "500"), eventually { vm.state.first { it.error != null } }.error)
        f.server.close()
        vm.onPasswordChange("again")
        vm.submit()
        assertEquals(UiMessage.of(TextKeys.ANDROID_LOGIN_ERROR_UNREACHABLE, address), eventually { vm.state.first { it.error != null } }.error)
    }

    @Test
    fun `A00_5 the server's languages are offered once the address is typed`() = signInTest { f, vm ->
        f.server.on("GET", "/api/v1/i18n/languages", FakeServer.json(200, ServerJson.languages("en" to "English", "fr" to "Français")))
        assertEquals(listOf("de", "en"), vm.state.value.languages.map { it.code })

        vm.onAddressChange(f.address.value)
        advanceTimeBy(700)

        assertEquals(listOf("de", "en", "fr"), eventually { vm.state.first { it.languages.size == 3 } }.languages.map { it.code })
    }

    @Test
    fun `A00_5 choosing a language before sign-in applies at once and loads the sign-in texts`() = signInTest { f, vm ->
        f.server.on("GET", "/api/v1/i18n/de", FakeServer.json(200, ServerJson.texts("android.login.title" to "Anmelden")))
        f.server.on("GET", "/api/v1/i18n/en", FakeServer.json(200, "{}"))
        vm.onAddressChange(f.address.value)

        vm.onLanguageChange("de")

        assertEquals("de", eventually { f.texts.language.first { it == "de" } })
        awaitCondition { !(f.cache.textsOf("de").isEmpty()) }
        assertEquals("Anmelden", f.cache.textsOf("de")["android.login.title"])
        assertFalse(f.cache.bundle("de")!!.signedIn)
    }

    @Test
    fun `A01_2 the reason of a sign-out is shown`() = signInTest { f, _ ->
        f.signedIn()
        f.server.on("DELETE", "/api/v1/me/tokens/42", FakeServer.problem(503, "UNAVAILABLE"))
        f.session.signOut()
        val vm = main.owned(SignInViewModel(f.session, f.texts, f.settings))

        assertEquals(UiMessage.of(TextKeys.ANDROID_LOGIN_SIGNED_OUT_OFFLINE, "Example Phone 1"), eventually { vm.state.first { it.notice != null } }.notice)
        assertEquals(f.address.value, eventually { vm.state.first { it.address.isNotEmpty() } }.address)
    }

    @Test
    fun `A01_2 an ended session and a revoked token are explained`() = signInTest { f, vm ->
        f.signedIn()
        f.events.emit(de.tiktak.grocman.core.network.SessionEvent.TOKEN_REJECTED, token = "gms_secret")
        assertEquals(UiMessage.of(TextKeys.ANDROID_LOGIN_SESSION_ENDED), eventually { vm.state.first { it.notice != null } }.notice)

        f.signedIn()
        f.server.on("DELETE", "/api/v1/me/tokens/42", FakeServer.noContent())
        f.session.signOut()
        val signedOut = UiMessage.of(TextKeys.ANDROID_LOGIN_SIGNED_OUT)
        assertEquals(signedOut, eventually { vm.state.first { it.notice == signedOut } }.notice)
    }

    @Test
    fun `A00_11 an invalidated key is explained`() = signInTest { f, _ ->
        f.signedIn()
        f.session.acceptUnlockOffer()
        val next = f.restarted()
        next.session.start()
        next.keys.invalidate(de.tiktak.grocman.core.security.KeyProtection.USER_AUTHENTICATION)
        next.session.unlock()

        val vm = main.owned(SignInViewModel(next.session, next.texts, next.settings))
        assertEquals(UiMessage.of(TextKeys.ANDROID_LOGIN_KEY_INVALIDATED), eventually { vm.state.first { it.notice != null } }.notice)
    }

    @Test
    fun `Q-SEC-4 lock-out minutes are rounded up, at least one, five without header`() {
        assertEquals(1L, LockoutMinutes.of(1))
        assertEquals(1L, LockoutMinutes.of(0))
        assertEquals(2L, LockoutMinutes.of(61))
        assertEquals(5L, LockoutMinutes.of(null))
    }
}
