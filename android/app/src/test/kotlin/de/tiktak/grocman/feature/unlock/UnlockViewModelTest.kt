package de.tiktak.grocman.feature.unlock

import kotlinx.coroutines.flow.first
import de.tiktak.grocman.testing.eventually
import de.tiktak.grocman.core.i18n.generated.TextKeys
import de.tiktak.grocman.core.session.SessionState
import de.tiktak.grocman.core.ui.UiMessage
import de.tiktak.grocman.testing.FakeDeviceAuthenticator.Answer
import de.tiktak.grocman.testing.MainDispatcherRule
import de.tiktak.grocman.testing.SessionFixture
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** A00.11 / A01.1: the lock screen and the offer after the first sign-in. */
class UnlockViewModelTest {

    /** Every action sets `busy` before it returns, so the first idle state is the one after the action. */
    private suspend fun UnlockViewModel.idle(): UnlockUiState = eventually { state.first { !it.busy } }

    @get:Rule
    val main = MainDispatcherRule()

    @Test
    fun `A00_11 unlocking opens the session, a dismissed dialog says so`() = runTest(main.dispatcher) {
        SessionFixture(backgroundScope).use { f ->
            f.signedIn()
            f.session.acceptUnlockOffer()
            val next = f.restarted()
            next.session.start()
            val vm = main.owned(UnlockViewModel(next.session))

            next.authenticator.nextOutcome = Answer.CANCEL
            vm.unlock()
            assertEquals(UnlockUiState(message = UiMessage.of(TextKeys.ANDROID_UNLOCK_FAILED)), vm.idle())

            next.authenticator.nextOutcome = Answer.UNLOCK
            vm.unlock()
            assertEquals(UnlockUiState(), vm.idle())
            next.awaitState { it is SessionState.SignedIn }
        }
    }

    @Test
    fun `H3 A00_11 lock-out, nothing enrolled and a sensor error each have their own message, the app stays locked`() = runTest(main.dispatcher) {
        SessionFixture(backgroundScope).use { f ->
            f.signedIn()
            f.session.acceptUnlockOffer()
            val next = f.restarted()
            next.session.start()
            val vm = main.owned(UnlockViewModel(next.session))

            mapOf(
                Answer.LOCKED_OUT_TEMPORARILY to TextKeys.ANDROID_UNLOCK_LOCKED_OUT_TEMPORARILY,
                Answer.LOCKED_OUT to TextKeys.ANDROID_UNLOCK_LOCKED_OUT,
                Answer.NOT_ENROLLED to TextKeys.ANDROID_UNLOCK_NOT_ENROLLED,
                Answer.HARDWARE_ERROR to TextKeys.ANDROID_UNLOCK_HARDWARE_ERROR,
                Answer.FAIL to TextKeys.ANDROID_UNLOCK_FAILED,
            ).forEach { (answer, key) ->
                next.authenticator.nextOutcome = answer
                vm.unlock()
                assertEquals("$answer", UnlockUiState(message = UiMessage.of(key)), vm.idle())
                assertEquals(SessionState.Locked, next.session.state.value)
            }
        }
    }

    @Test
    fun `A00_11 sign in with the password instead`() = runTest(main.dispatcher) {
        SessionFixture(backgroundScope).use { f ->
            f.signedIn()
            f.session.acceptUnlockOffer()
            val next = f.restarted()
            next.session.start()

            main.owned(UnlockViewModel(next.session)).signInWithPassword()

            assertEquals(SessionState.SignedOut(null), next.awaitState { it is SessionState.SignedOut })
        }
    }

    @Test
    fun `A01_1 the offer can be accepted, and a failed setup is reported`() = runTest(main.dispatcher) {
        SessionFixture(backgroundScope).use { f ->
            f.signedIn()
            val vm = main.owned(UnlockViewModel(f.session))

            f.authenticator.nextOutcome = Answer.FAIL
            vm.acceptOffer()
            assertEquals(UnlockUiState(message = UiMessage.of(TextKeys.ANDROID_UNLOCK_SETUP_FAILED)), vm.idle())

            f.authenticator.nextOutcome = Answer.UNLOCK
            vm.acceptOffer()
            assertEquals(UnlockUiState(), vm.idle())
            assertTrue(f.settings.current().unlockEnabled)
        }
    }

    @Test
    fun `A01_1 the offer can be declined`() = runTest(main.dispatcher) {
        SessionFixture(backgroundScope).use { f ->
            f.signedIn()
            val vm = main.owned(UnlockViewModel(f.session))
            vm.declineOffer()
            f.awaitState { it is SessionState.SignedIn }
            assertEquals(false, f.settings.current().unlockEnabled)
        }
    }
}
