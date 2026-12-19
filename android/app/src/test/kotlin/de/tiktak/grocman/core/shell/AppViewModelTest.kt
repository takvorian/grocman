package de.tiktak.grocman.core.shell

import de.tiktak.grocman.testing.eventually
import de.tiktak.grocman.testing.awaitCondition
import de.tiktak.grocman.testing.settle
import de.tiktak.grocman.core.session.SessionState
import de.tiktak.grocman.core.storage.ColorSchemeChoice
import de.tiktak.grocman.testing.FakeServer
import de.tiktak.grocman.testing.MainDispatcherRule
import de.tiktak.grocman.testing.SessionFixture
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** A00.1 / A00.5 / A00.9: the root of the app starts the session and refreshes the texts. */
class AppViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    @Test
    fun `A00_1 starts the session and follows the colour scheme`() = runTest(main.dispatcher) {
        SessionFixture(backgroundScope).use { f ->
            val vm = AppViewModel(f.session, f.texts, f.settings, emptySet())

            assertEquals(SessionState.SignedOut(), vm.sessionState.value)
            assertEquals("en", vm.texts.value.language)
            f.settings.setColorScheme(ColorSchemeChoice.LIGHT)
            assertEquals(ColorSchemeChoice.LIGHT, eventually { vm.colorScheme.first { it == ColorSchemeChoice.LIGHT } })
            assertTrue(vm.features.isEmpty())
        }
    }

    @Test
    fun `Q-I18N-4 at start the texts of the stored server are refreshed`() = runTest(main.dispatcher) {
        SessionFixture(backgroundScope).use { f ->
            f.signedIn()
            f.session.declineUnlockOffer()
            val next = f.restarted()
            f.server.requests.clear()
            next.server.on("GET", "/api/v1/i18n/en", FakeServer.json(200, "{}"))

            val vm = AppViewModel(next.session, next.texts, next.settings, emptySet())

            eventually { vm.sessionState.first { it is SessionState.SignedIn } }
            awaitCondition { !(next.server.requestsTo("GET", "/api/v1/i18n/en").isEmpty()) }
            assertEquals("Bearer gms_secret", next.server.requestsTo("GET", "/api/v1/i18n/en").first().headers["Authorization"])
            val claim = vm.keepUnlocked()
            assertTrue(next.appLock.isKeptUnlocked)
            claim.release()
        }
    }

    @Test
    fun `Q-I18N-4 signed out with a known server the anonymous texts are refreshed`() = runTest(main.dispatcher) {
        SessionFixture(backgroundScope).use { f ->
            f.settings.setServerAddress(f.address)
            f.server.on("GET", "/api/v1/i18n/en", FakeServer.json(200, "{}"))

            AppViewModel(f.session, f.texts, f.settings, emptySet())

            awaitCondition { f.server.requestsTo("GET", "/api/v1/i18n/en").isNotEmpty() }
            assertEquals(null, f.server.requestsTo("GET", "/api/v1/i18n/en").first().headers["Authorization"])
        }
    }

    @Test
    fun `H1 A00_11 the shell user is kept while locked again and dropped when signed out`() = runTest(main.dispatcher) {
        SessionFixture(backgroundScope).use { f ->
            val vm = AppViewModel(f.session, f.texts, f.settings, emptySet())
            f.signedIn()
            f.session.acceptUnlockOffer()
            awaitCondition { vm.shellUser.value?.displayName == "Alex Example" }

            f.visibility.background()
            settle()
            f.clock.advanceMinutes(5)
            f.visibility.foreground()
            awaitCondition { vm.sessionState.value == SessionState.Locked }
            assertEquals("Alex Example", vm.shellUser.value?.displayName)

            f.session.signInWithPasswordInstead()
            awaitCondition { vm.shellUser.value == null }
        }
    }
}
