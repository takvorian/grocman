package de.tiktak.grocman.feature.setting

import de.tiktak.grocman.testing.eventually
import de.tiktak.grocman.core.i18n.generated.TextKeys
import de.tiktak.grocman.core.security.KeyProtection
import de.tiktak.grocman.core.security.LockDelay
import de.tiktak.grocman.core.security.UnlockAvailability
import de.tiktak.grocman.core.session.SessionState
import de.tiktak.grocman.core.session.SignOutNotice
import de.tiktak.grocman.core.storage.ColorSchemeChoice
import de.tiktak.grocman.core.ui.UiMessage
import de.tiktak.grocman.testing.FakeDeviceAuthenticator.Answer
import de.tiktak.grocman.testing.FakeServer
import de.tiktak.grocman.testing.MainDispatcherRule
import de.tiktak.grocman.testing.ServerJson
import de.tiktak.grocman.testing.SessionFixture
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** A01.6 / A00.5 / A00.9 / A00.11: the settings of the app. */
class SettingsViewModelTest {

    /**
     * The state after an action, recognised by its [outcome]: the state follows the view model's own changes and the
     * store with a delay, so "not busy" alone may still be the state before the action.
     */
    private suspend fun SettingsViewModel.after(outcome: (SettingsUiState) -> Boolean): SettingsUiState =
        eventually { state.first { !it.busy && outcome(it) } }

    @get:Rule
    val main = MainDispatcherRule()

    private fun settingsTest(block: suspend TestScope.(SessionFixture, SettingsViewModel) -> Unit) = runTest(main.dispatcher) {
        SessionFixture(backgroundScope).use { f ->
            f.server.on("GET", "/api/v1/i18n/languages", FakeServer.json(200, ServerJson.languages("en" to "English", "it" to "Italiano")))
            f.signedIn(ServerJson.me(language = "en"))
            f.session.declineUnlockOffer()
            block(f, main.owned(SettingsViewModel(f.session, f.settings, f.texts)))
        }
    }

    @Test
    fun `A01_6 shows the server, the languages of server and app, and whether unlocking is possible`() = settingsTest { f, vm ->
        val state = eventually { vm.state.first { it.languages.isNotEmpty() && it.settings.serverAddress != null } }
        assertEquals(f.address, state.settings.serverAddress)
        assertEquals(listOf("de", "en", "it"), state.languages.map { it.code })
        assertTrue(state.unlockAvailable)
    }

    @Test
    fun `A00_9 the colour scheme is stored`() = settingsTest { f, vm ->
        vm.chooseColorScheme(ColorSchemeChoice.DARK)
        vm.after { it.settings.colorScheme == ColorSchemeChoice.DARK }
        assertEquals(ColorSchemeChoice.DARK, f.settings.current().colorScheme)
    }

    @Test
    fun `A00_11 the lock time is stored`() = settingsTest { f, vm ->
        vm.chooseLockDelay(LockDelay.FIFTEEN_MINUTES)
        vm.after { it.settings.lockDelay == LockDelay.FIFTEEN_MINUTES }
        assertEquals(LockDelay.FIFTEEN_MINUTES, f.settings.current().lockDelay)
    }

    @Test
    fun `A00_11 unlocking is switched on and off, a failure is reported`() = settingsTest { f, vm ->
        f.authenticator.nextOutcome = Answer.CANCEL
        vm.setUnlockEnabled(true)
        assertEquals(UiMessage.of(TextKeys.ANDROID_UNLOCK_SETUP_FAILED), vm.after { it.message != null }.message)

        f.authenticator.nextOutcome = Answer.UNLOCK
        vm.setUnlockEnabled(true)
        vm.after { it.message == null && it.settings.unlockEnabled }
        assertEquals(KeyProtection.USER_AUTHENTICATION, f.store.load()!!.token.protection)

        vm.setUnlockEnabled(false)
        vm.after { !it.settings.unlockEnabled }
        assertFalse(f.settings.current().unlockEnabled)
    }

    @Test
    fun `A00_5 the language is switched and stored at the user, a failure is reported`() = settingsTest { f, vm ->
        f.server.on("PATCH", "/api/v1/me", FakeServer.problem(400, "VALIDATION_FAILED"))
        vm.chooseLanguage("it")
        assertEquals(UiMessage.of(TextKeys.ANDROID_SETTINGS_LANGUAGE_NOT_SAVED), vm.after { it.message != null }.message)
        assertEquals("it", eventually { f.texts.language.first { it == "it" } })

        f.server.on("PATCH", "/api/v1/me", FakeServer.json(200, ServerJson.me(language = "de")))
        vm.chooseLanguage("de")
        vm.after { it.message == null }
        assertEquals("de", (f.session.state.value as SessionState.SignedIn).user.language)
    }

    @Test
    fun `A01_6 sign out`() = settingsTest { f, vm ->
        f.server.on("DELETE", "/api/v1/me/tokens/42", FakeServer.noContent())
        vm.signOut()
        assertEquals(SessionState.SignedOut(SignOutNotice.SignedOut), f.awaitState { it is SessionState.SignedOut })
    }

    @Test
    fun `A00_11 without biometrics the switch is not offered`() = runTest(main.dispatcher) {
        SessionFixture(backgroundScope).use { f ->
            f.authenticator.availability = UnlockAvailability.UNSUPPORTED
            f.session.start()
            assertFalse(main.owned(SettingsViewModel(f.session, f.settings, f.texts)).state.value.unlockAvailable)
        }
    }
}
