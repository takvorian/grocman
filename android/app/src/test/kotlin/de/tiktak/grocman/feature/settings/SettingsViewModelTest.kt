package de.tiktak.grocman.feature.settings

import de.tiktak.grocman.testing.settle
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** A01.6 / A00.5 / A00.9 / A00.11: the settings of the app. */
class SettingsViewModelTest {

    private suspend fun SettingsViewModel.idle(): SettingsUiState {
        settle()
        return eventually { state.first { !it.busy } }
    }

    @get:Rule
    val main = MainDispatcherRule()

    private fun settingsTest(block: suspend TestScope.(SessionFixture, SettingsViewModel) -> Unit) = runTest(main.dispatcher) {
        SessionFixture(backgroundScope).use { f ->
            f.server.on("GET", "/api/v1/i18n/languages", FakeServer.json(200, ServerJson.languages("en" to "English", "it" to "Italiano")))
            f.signedIn(ServerJson.me(language = "en"))
            f.session.declineUnlockOffer()
            block(f, SettingsViewModel(f.session, f.settings, f.texts))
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
        vm.idle()
        assertEquals(ColorSchemeChoice.DARK, f.settings.current().colorScheme)
        assertEquals(ColorSchemeChoice.DARK, eventually { vm.state.first { it.settings.colorScheme == ColorSchemeChoice.DARK } }.settings.colorScheme)
    }

    @Test
    fun `A00_11 the lock time is stored`() = settingsTest { f, vm ->
        vm.chooseLockDelay(LockDelay.FIFTEEN_MINUTES)
        vm.idle()
        assertEquals(LockDelay.FIFTEEN_MINUTES, f.settings.current().lockDelay)
    }

    @Test
    fun `A00_11 unlocking is switched on and off, a failure is reported`() = settingsTest { f, vm ->
        f.authenticator.nextOutcome = Answer.CANCEL
        vm.setUnlockEnabled(true)
        assertEquals(UiMessage.of(TextKeys.ANDROID_UNLOCK_SETUP_FAILED), vm.idle().message)

        f.authenticator.nextOutcome = Answer.UNLOCK
        vm.setUnlockEnabled(true)
        assertNull(vm.idle().message)
        assertEquals(KeyProtection.USER_AUTHENTICATION, f.store.load()!!.token.protection)

        vm.setUnlockEnabled(false)
        vm.idle()
        assertFalse(f.settings.current().unlockEnabled)
    }

    @Test
    fun `A00_5 the language is switched and stored at the user, a failure is reported`() = settingsTest { f, vm ->
        f.server.on("PATCH", "/api/v1/me", FakeServer.problem(400, "VALIDATION_FAILED"))
        vm.chooseLanguage("it")
        assertEquals(UiMessage.of(TextKeys.ANDROID_SETTINGS_LANGUAGE_NOT_SAVED), vm.idle().message)
        assertEquals("it", eventually { f.texts.language.first { it == "it" } })

        f.server.on("PATCH", "/api/v1/me", FakeServer.json(200, ServerJson.me(language = "de")))
        vm.chooseLanguage("de")
        assertNull(vm.idle().message)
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
            assertFalse(SettingsViewModel(f.session, f.settings, f.texts).state.value.unlockAvailable)
        }
    }
}
