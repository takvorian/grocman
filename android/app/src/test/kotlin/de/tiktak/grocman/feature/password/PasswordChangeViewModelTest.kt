package de.tiktak.grocman.feature.password

import de.tiktak.grocman.testing.eventually
import de.tiktak.grocman.core.i18n.generated.TextKeys
import de.tiktak.grocman.core.network.SessionEvent
import de.tiktak.grocman.core.security.LockDelay
import de.tiktak.grocman.core.session.SessionState
import de.tiktak.grocman.core.ui.UiMessage
import de.tiktak.grocman.testing.FakeServer
import de.tiktak.grocman.testing.MainDispatcherRule
import de.tiktak.grocman.testing.ServerJson
import de.tiktak.grocman.testing.SessionFixture
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/** W01.3 for the app: the forced password change. */
class PasswordChangeViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    private fun passwordTest(block: suspend TestScope.(SessionFixture, PasswordChangeViewModel) -> Unit) = runTest(main.dispatcher) {
        SessionFixture(backgroundScope).use { f ->
            f.signedIn(ServerJson.me(mustChangePassword = true))
            block(f, main.owned(PasswordChangeViewModel(f.session)))
        }
    }

    private fun PasswordChangeViewModel.fill(current: String, new: String, repeat: String = new) {
        onCurrentChange(current)
        onNewChange(new)
        onRepeatChange(repeat)
    }

    @Test
    fun `W01_3 all fields are required and the repetition must match`() = passwordTest { _, vm ->
        vm.submit()
        val required = UiMessage.of(TextKeys.ANDROID_LOGIN_ERROR_REQUIRED)
        assertEquals(PasswordChangeUiState(currentError = required, newError = required, repeatError = required), vm.state.value)

        vm.fill("old", "new password", "other")
        vm.submit()
        assertEquals(UiMessage.of(TextKeys.ANDROID_PASSWORD_MISMATCH), vm.state.value.repeatError)
        assertNull(vm.state.value.currentError)
    }

    @Test
    fun `W01_3 a successful change continues the session and clears the fields`() = passwordTest { f, vm ->
        f.server.on("PUT", "/api/v1/me/password", FakeServer.noContent())
        f.server.on("GET", "/api/v1/me", FakeServer.json(200, ServerJson.me()))
        vm.fill("initial", "a long new password")
        vm.submit()

        f.awaitState { it is SessionState.UnlockOffer }
        assertEquals(PasswordChangeUiState(), eventually { vm.state.first { !it.busy } })
    }

    @Test
    fun `W01_3 field errors of the server are shown at their fields in the server's words`() = passwordTest { f, vm ->
        f.server.on(
            "PUT",
            "/api/v1/me/password",
            FakeServer.problem(
                400,
                "VALIDATION_FAILED",
                errors = """[{"field":"currentPassword","code":"PASSWORD_WRONG","message":"Falsch"},""" +
                    """{"field":"newPassword","code":"PASSWORD_TOO_SHORT","message":"Zu kurz"}]""",
            ),
        )
        vm.fill("x", "short")
        vm.submit()

        val state = eventually { vm.state.first { it.currentError != null } }
        assertEquals(UiMessage.server("Falsch"), state.currentError)
        assertEquals(UiMessage.server("Zu kurz"), state.newError)
        assertNull(state.error)
    }

    @Test
    fun `W01_3 other errors are shown above the form`() = passwordTest { f, vm ->
        f.server.on("PUT", "/api/v1/me/password", FakeServer.problem(422, "PASSWORD_REUSED", "Not the same password"))
        f.server.on("PUT", "/api/v1/me/password", FakeServer.json(500, "oops"))
        f.server.on("PUT", "/api/v1/me/password", FakeServer.noContent())
        f.server.on("GET", "/api/v1/me", FakeServer.json(200, "not json"))
        vm.fill("x", "same")

        vm.submit()
        assertEquals(UiMessage.server("Not the same password"), eventually { vm.state.first { it.error != null } }.error)
        vm.onRepeatChange("same")
        vm.submit()
        assertEquals(UiMessage.of(TextKeys.ANDROID_COMMON_UNEXPECTED, "500"), eventually { vm.state.first { it.error != null } }.error)
        vm.onRepeatChange("same")
        vm.submit()
        assertEquals(UiMessage.of(TextKeys.ANDROID_COMMON_UNEXPECTED, "200"), eventually { vm.state.first { it.error != null } }.error)
        val address = f.address
        f.server.close()
        vm.onRepeatChange("same")
        vm.submit()
        assertEquals(UiMessage.of(TextKeys.ANDROID_COMMON_NO_CONNECTION), eventually { vm.state.first { it.error != null } }.error)
        assertEquals(address, f.settings.current().serverAddress)
    }

    @Test
    fun `W01_3 sign out instead`() = passwordTest { f, vm ->
        f.server.on("DELETE", "/api/v1/me/tokens/42", FakeServer.noContent())
        vm.signOut()
        f.awaitState { it is SessionState.SignedOut }
    }

    @Test
    fun `A01_6 signing out forgets the typed passwords at once, a second tap does nothing`() = passwordTest { f, vm ->
        f.server.on("DELETE", OWN_TOKEN, FakeServer.noContent())
        val answer = f.server.holdNext("DELETE", OWN_TOKEN)
        vm.fill("initial", "a long new password")
        vm.signOut()
        answer.awaitArrival()
        assertEquals(PasswordChangeUiState(busy = true), vm.state.value)
        vm.signOut()

        answer.release()

        f.awaitState { it is SessionState.SignedOut }
        assertEquals(PasswordChangeUiState(), eventually { vm.state.first { !it.busy } })
        assertEquals(1, f.server.requestsTo("DELETE", OWN_TOKEN).size)
    }

    @Test
    fun `A01_2 A01_6 a session ended by a 401 forgets the typed passwords`() = passwordTest { f, vm ->
        vm.fill("initial", "a long new password")

        f.events.emit(SessionEvent.TOKEN_REJECTED, token = "gms_secret")

        assertEquals(PasswordChangeUiState(), eventually { vm.state.first { it.current.isEmpty() } })
    }

    @Test
    fun `A01_2 A01_6 the answer to a change of the ended session does not bring the passwords back`() = passwordTest { f, vm ->
        f.server.on("PUT", "/api/v1/me/password", FakeServer.problem(422, "PASSWORD_REUSED"))
        val answer = f.server.holdNext("PUT", "/api/v1/me/password")
        vm.fill("initial", "a long new password")
        vm.submit()
        answer.awaitArrival()
        f.events.emit(SessionEvent.TOKEN_REJECTED, token = "gms_secret")
        eventually { vm.state.first { !it.busy } }
        // The form of the next user.
        f.signedIn(ServerJson.me(mustChangePassword = true))
        vm.onCurrentChange("next")
        answer.release()

        // By the end of a later request the late answer has been dealt with.
        f.server.on("PUT", "/api/v1/me/password", FakeServer.problem(422, "PASSWORD_REUSED"))
        f.session.changePassword("a", "b")

        assertEquals(PasswordChangeUiState(current = "next"), vm.state.value)
    }

    @Test
    fun `A00_11 locking keeps what was typed`() = passwordTest { f, vm ->
        f.settings.setUnlockEnabled(true)
        f.setLockDelay(LockDelay.IMMEDIATELY)
        vm.fill("initial", "a long new password")

        f.goToBackground()

        assertEquals(SessionState.Locked, f.session.state.value)
        assertEquals("initial", vm.state.value.current)
    }

    private companion object {
        const val OWN_TOKEN = "/api/v1/me/tokens/42"
    }
}
