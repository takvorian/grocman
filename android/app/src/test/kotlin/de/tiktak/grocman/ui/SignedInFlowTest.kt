package de.tiktak.grocman.ui

import android.net.Uri

import android.content.Intent

import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import de.tiktak.grocman.core.i18n.generated.TextKeys
import de.tiktak.grocman.core.security.AppLock
import de.tiktak.grocman.core.security.LockDelay
import de.tiktak.grocman.core.storage.ColorSchemeChoice
import de.tiktak.grocman.core.storage.DeviceSettingsRepository
import de.tiktak.grocman.feature.settings.ui.SettingsTags
import de.tiktak.grocman.testing.AppDriver
import de.tiktak.grocman.testing.FakeAppVisibility
import de.tiktak.grocman.testing.FakeClock
import de.tiktak.grocman.testing.FakeDeviceAuthenticator
import de.tiktak.grocman.testing.FakeDeviceAuthenticator.Answer
import de.tiktak.grocman.testing.FakeServer
import de.tiktak.grocman.testing.ServerJson
import de.tiktak.grocman.testing.TestCookingFeature
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasContentDescription
import de.tiktak.grocman.core.shell.ui.TOP_BAR_TAG
import androidx.compose.ui.test.assertCountEquals
import de.tiktak.grocman.feature.login.ui.SignInTags
import androidx.compose.ui.semantics.SemanticsProperties
import org.junit.Assert.assertNotEquals
import de.tiktak.grocman.testing.TestCookingViewModel
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** A00.2, A00.5, A00.8, A00.9, A00.11, A01.6: the signed-in app on Robolectric with fakes for the device (D7). */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
class SignedInFlowTest {

    private companion object {
        const val TIMEOUT = 10_000L
    }

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createEmptyComposeRule()

    @Inject
    lateinit var authenticator: FakeDeviceAuthenticator

    @Inject
    lateinit var visibility: FakeAppVisibility

    @Inject
    lateinit var clock: FakeClock

    @Inject
    lateinit var appLock: AppLock

    @Inject
    lateinit var settings: DeviceSettingsRepository

    private val server = FakeServer()
    private lateinit var app: AppDriver

    @Before
    fun setUp() {
        hilt.inject()
        app = AppDriver(compose, server)
    }

    @After
    fun tearDown() = app.close()

    private fun signIn(
        permissions: List<String> = listOf("STOCK_READ"),
        acceptUnlock: Boolean = false,
        launch: () -> Unit = { app.launch() },
    ) {
        val me = ServerJson.me(permissions = permissions, language = "en")
        server.on("POST", "/api/v1/auth/tokens", FakeServer.json(200, ServerJson.tokenSignIn(me = me)))
        server.on("GET", "/api/v1/me", FakeServer.json(200, me), always = true)
        server.on("GET", "/api/v1/i18n/en", FakeServer.json(200, "{}"), always = true)
        server.on("GET", "/api/v1/i18n/de", FakeServer.json(200, "{}"), always = true)
        server.on("GET", "/api/v1/i18n/languages", FakeServer.json(200, ServerJson.languages("en" to "English", "de" to "Deutsch")), always = true)
        launch()
        app.signIn()
        app.await(app.en(TextKeys.ANDROID_UNLOCK_OFFER_TITLE))
        app.click(app.en(if (acceptUnlock) TextKeys.ANDROID_UNLOCK_OFFER_ACCEPT else TextKeys.ANDROID_UNLOCK_OFFER_DECLINE))
        app.await(app.en(TextKeys.ANDROID_START_WELCOME, "Alex Example"))
    }

    @Test
    fun `H8 A00_2 More stays selected while Settings is open`() {
        signIn()

        openSettings()

        compose.onNode(hasText(app.en(TextKeys.ANDROID_NAV_MORE)) and hasClickAction()).assertIsSelected()
        compose.onNode(hasText(app.en(TextKeys.ANDROID_NAV_START)) and hasClickAction()).assertIsNotSelected()
    }

    @Test
    fun `H8 the shell's top bar shows the screen's title, its back arrow and the actions a feature contributes`() {
        signIn(permissions = listOf("MEALPLAN_WRITE"))
        openSettings()
        compose.onNode(hasTestTag(TOP_BAR_TAG)).assertExists()
        compose.onNode(hasContentDescription(app.en(TextKeys.ANDROID_COMMON_BACK)) and hasClickAction()).performClick()
        app.await(app.en(TextKeys.ANDROID_MORE_SETTINGS))
        compose.onNode(hasTestTag(TOP_BAR_TAG)).assertDoesNotExist()

        app.click(app.en(TextKeys.ANDROID_NAV_COOKING))
        val before = TestCookingFeature.actionClicks
        compose.onNode(hasContentDescription(TestCookingFeature.ACTION_LABEL) and hasClickAction()).performClick()
        compose.runOnIdle { assertEquals(before + 1, TestCookingFeature.actionClicks) }
    }

    @Test
    fun `H9 a link delivered to the running activity opens its screen`() {
        signIn(permissions = listOf("MEALPLAN_WRITE"))

        app.scenario!!.onActivity { it.onNewIntent(Intent(Intent.ACTION_VIEW, Uri.parse("grocman:p:42"))) }

        app.awaitTag(TestCookingFeature.SCREEN_TAG).assertTextEquals(app.en(TextKeys.ANDROID_NAV_COOKING) + " 42")
    }

    private fun openSettings() {
        app.click(app.en(TextKeys.ANDROID_NAV_MORE))
        app.click(app.en(TextKeys.ANDROID_MORE_SETTINGS))
        app.await(app.en(TextKeys.ANDROID_SETTINGS_TITLE))
    }

    @Test
    fun `A00_8 navigation shows only entries with feature and permission`() {
        signIn(permissions = listOf("STOCK_READ", "RECIPE_READ"))

        assertTrue(app.isShown(app.en(TextKeys.ANDROID_NAV_START)))
        assertTrue(app.isShown(app.en(TextKeys.ANDROID_NAV_MORE)))
        // Cooking exists (test feature) but needs MEALPLAN_WRITE (Q-SEC-5: cooking is part of it), RECIPE_READ is not enough.
        assertFalse(app.isShown(app.en(TextKeys.ANDROID_NAV_COOKING)))
        assertFalse(app.isShown(app.en(TextKeys.ANDROID_NAV_STOCK)))
        assertFalse(app.isShown(app.en(TextKeys.ANDROID_NAV_SHOPPING)))
        app.click(app.en(TextKeys.ANDROID_NAV_MORE))
        app.await(app.en(TextKeys.ANDROID_MORE_SETTINGS))
        assertFalse(app.isShown(app.en(TextKeys.ANDROID_MORE_INVENTORY)))
    }

    @Test
    fun `A00_2 A00_11 a registered feature with permission appears and keeps the app unlocked while shown`() {
        signIn(permissions = listOf("MEALPLAN_WRITE"), acceptUnlock = true)

        app.click(app.en(TextKeys.ANDROID_NAV_COOKING))
        app.awaitTag(TestCookingFeature.SCREEN_TAG)
        compose.waitUntil(5_000) { appLock.isKeptUnlocked }

        visibility.background()
        clock.advanceMinutes(30)
        visibility.foreground()
        compose.waitForIdle()
        app.awaitTag(TestCookingFeature.SCREEN_TAG)

        app.click(app.en(TextKeys.ANDROID_NAV_START))
        app.await(app.en(TextKeys.ANDROID_START_WELCOME, "Alex Example"))
        compose.waitUntil(5_000) { !appLock.isKeptUnlocked }
    }

    @Test
    fun `A00_11 after the background time the app must be unlocked again`() {
        signIn(acceptUnlock = true)
        authenticator.nextOutcome = Answer.CANCEL

        visibility.background()
        clock.advanceMinutes(5)
        visibility.foreground()

        app.await(app.en(TextKeys.ANDROID_UNLOCK_TITLE))
        app.await(app.en(TextKeys.ANDROID_UNLOCK_FAILED))
        authenticator.nextOutcome = Answer.UNLOCK
        app.click(app.en(TextKeys.ANDROID_UNLOCK_BUTTON))
        app.await(app.en(TextKeys.ANDROID_START_WELCOME, "Alex Example"))
    }

    @Test
    fun `H1 A00_11 locking keeps the open destination and its unsaved input, hidden while locked`() {
        signIn(permissions = listOf("MEALPLAN_WRITE"), acceptUnlock = true)
        app.click(app.en(TextKeys.ANDROID_NAV_COOKING))
        app.clickTag(TestCookingFeature.OPEN_NOTE_TAG)
        app.awaitTag(TestCookingFeature.NOTE_TAG).performTextInput("Half the salt")
        authenticator.nextOutcome = Answer.CANCEL

        visibility.background()
        clock.advanceMinutes(5)
        visibility.foreground()

        app.await(app.en(TextKeys.ANDROID_UNLOCK_FAILED))
        // Neither drawn nor reachable by accessibility services while locked.
        compose.onNodeWithTag(TestCookingFeature.NOTE_TAG).assertDoesNotExist()
        assertFalse(app.isShown("Half the salt"))
        authenticator.nextOutcome = Answer.UNLOCK
        app.click(app.en(TextKeys.ANDROID_UNLOCK_BUTTON))
        app.awaitTag(TestCookingFeature.NOTE_TAG).assertTextEquals("Half the salt")
    }

    private fun lockAgain() {
        authenticator.nextOutcome = Answer.CANCEL
        visibility.background()
        clock.advanceMinutes(5)
        visibility.foreground()
        app.await(app.en(TextKeys.ANDROID_UNLOCK_FAILED))
    }

    private fun unlock() {
        authenticator.nextOutcome = Answer.UNLOCK
        app.click(app.en(TextKeys.ANDROID_UNLOCK_BUTTON))
    }

    private fun deliverLink(uri: String) {
        app.scenario!!.onActivity { it.onNewIntent(Intent(Intent.ACTION_VIEW, Uri.parse(uri))) }
        compose.waitForIdle()
    }

    @Test
    fun `N1 A00_11 a dialog of the shell is neither shown nor operable while locked, the screen and the dialog come back after unlocking`() {
        signIn(acceptUnlock = true)
        openSettings()
        app.clickTag(SettingsTags.SIGN_OUT)
        app.await(app.en(TextKeys.ANDROID_SETTINGS_SIGN_OUT_CONFIRM_TEXT))

        lockAgain()

        // No dialog window in any root, and nothing of the confirmation to click.
        assertEquals(0, compose.onAllNodes(isDialog()).fetchSemanticsNodes().size)
        compose.onAllNodes(hasText(app.en(TextKeys.ANDROID_SETTINGS_SIGN_OUT_CONFIRM_TEXT))).assertCountEquals(0)
        unlock()
        // After unlocking the shell's saved state is back, the open confirmation included; nothing was signed out.
        app.await(app.en(TextKeys.ANDROID_SETTINGS_SIGN_OUT_CONFIRM_TEXT))
        assertEquals(1, compose.onAllNodes(isDialog()).fetchSemanticsNodes().size)
        assertEquals(0, server.requestsTo("DELETE", "/api/v1/me/tokens/42").size)
    }

    private fun modelInstance(): String =
        app.awaitTag(TestCookingFeature.MODEL_TAG).fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()

    @Test
    fun `A01_2 A01_6 the view models of a session end with it, also when it ends from the lock screen`() {
        signIn(permissions = listOf("MEALPLAN_WRITE"), acceptUnlock = true)
        app.click(app.en(TextKeys.ANDROID_NAV_COOKING))
        app.clickTag(TestCookingFeature.OPEN_NOTE_TAG)
        val first = modelInstance()
        lockAgain()
        unlock()
        // A lock keeps the session: the same view model comes back.
        assertEquals(first, modelInstance())
        val cleared = TestCookingViewModel.cleared.get()
        val cancelled = TestCookingViewModel.cancelledJobs.get()
        lockAgain()

        app.click(app.en(TextKeys.ANDROID_UNLOCK_SIGN_IN_INSTEAD))
        app.awaitTag(SignInTags.PASSWORD)

        compose.waitUntil(TIMEOUT) { TestCookingViewModel.cleared.get() == cleared + 1 }
        assertEquals(cancelled + 1, TestCookingViewModel.cancelledJobs.get())
        val me = ServerJson.me(permissions = listOf("MEALPLAN_WRITE"), language = "en")
        server.on("POST", "/api/v1/auth/tokens", FakeServer.json(200, ServerJson.tokenSignIn(me = me)))
        compose.onNodeWithTag(SignInTags.USERNAME).performTextInput("alex")
        compose.onNodeWithTag(SignInTags.PASSWORD).performTextInput("secret")
        app.clickTag(SignInTags.SUBMIT)
        app.click(app.en(TextKeys.ANDROID_UNLOCK_OFFER_DECLINE))
        app.click(app.en(TextKeys.ANDROID_NAV_COOKING))
        app.clickTag(TestCookingFeature.OPEN_NOTE_TAG)
        assertNotEquals(first, modelInstance())
    }

    private fun back() = compose.runOnIdle { app.scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() } }

    @Test
    fun `L2 a screen hands a result back to the one below, kept across locking and recreating`() {
        signIn(permissions = listOf("MEALPLAN_WRITE"), acceptUnlock = true)
        app.click(app.en(TextKeys.ANDROID_NAV_COOKING))
        app.clickTag(TestCookingFeature.OPEN_PICKER_TAG)
        app.clickTag(TestCookingFeature.OPEN_PICK_TAG)

        app.clickTag(TestCookingFeature.CHOOSE_TAG)

        app.awaitTag(TestCookingFeature.PICKED_TAG).assertTextEquals(TestCookingFeature.CHOSEN_VALUE)
        lockAgain()
        unlock()
        app.awaitTag(TestCookingFeature.PICKED_TAG).assertTextEquals(TestCookingFeature.CHOSEN_VALUE)
        app.scenario!!.recreate()
        app.awaitTag(TestCookingFeature.PICKED_TAG).assertTextEquals(TestCookingFeature.CHOSEN_VALUE)
    }

    @Test
    fun `L2 replace swaps the current screen, Back leads to the one before it`() {
        signIn(permissions = listOf("MEALPLAN_WRITE"))
        app.click(app.en(TextKeys.ANDROID_NAV_COOKING))
        app.clickTag(TestCookingFeature.OPEN_PICKER_TAG)
        app.clickTag(TestCookingFeature.OPEN_PICK_TAG)

        app.clickTag(TestCookingFeature.REPLACE_TAG)
        app.awaitTag(TestCookingFeature.SCREEN_TAG).assertTextEquals(app.en(TextKeys.ANDROID_NAV_COOKING) + " 9")

        back()
        app.awaitTag(TestCookingFeature.OPEN_PICK_TAG)
    }

    @Test
    fun `A00_11 a one-shot event of a screen is handled once, not again after unlocking`() {
        signIn(permissions = listOf("MEALPLAN_WRITE"), acceptUnlock = true)
        app.click(app.en(TextKeys.ANDROID_NAV_COOKING))
        val before = TestCookingViewModel.handledEvents.get()
        app.clickTag(TestCookingFeature.OPEN_NOTE_TAG)
        compose.waitUntil(TIMEOUT) { TestCookingViewModel.handledEvents.get() == before + 1 }
        // The cooking screen (kept unlocked) must have left before locking.
        app.awaitTag(TestCookingFeature.NOTE_TAG)
        compose.waitUntil(TIMEOUT) { compose.onAllNodes(hasTestTag(TestCookingFeature.SCREEN_TAG)).fetchSemanticsNodes().isEmpty() }

        lockAgain()
        unlock()
        app.awaitTag(TestCookingFeature.NOTE_TAG)
        compose.waitForIdle()

        assertEquals(before + 1, TestCookingViewModel.handledEvents.get())
    }

    @Test
    fun `N2 A00_11 Back while locked never navigates in the shell`() {
        signIn(permissions = listOf("MEALPLAN_WRITE"), acceptUnlock = true)
        app.click(app.en(TextKeys.ANDROID_NAV_COOKING))
        app.clickTag(TestCookingFeature.OPEN_NOTE_TAG)
        app.awaitTag(TestCookingFeature.NOTE_TAG).performTextInput("Half the salt")
        lockAgain()

        compose.runOnIdle { app.scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() } }
        compose.runOnIdle { app.scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() } }

        unlock()
        app.awaitTag(TestCookingFeature.NOTE_TAG).assertTextEquals("Half the salt")
        compose.runOnIdle { app.scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() } }
        app.awaitTag(TestCookingFeature.SCREEN_TAG)
    }

    @Test
    fun `N4 a link arriving while locked waits and opens after unlocking`() {
        signIn(permissions = listOf("MEALPLAN_WRITE"), acceptUnlock = true)
        lockAgain()

        deliverLink("grocman:p:7")
        deliverLink("grocman:p:42")
        compose.onNodeWithTag(TestCookingFeature.SCREEN_TAG).assertDoesNotExist()

        unlock()
        app.awaitTag(TestCookingFeature.SCREEN_TAG).assertTextEquals(app.en(TextKeys.ANDROID_NAV_COOKING) + " 42")
    }

    /** Signs out through the settings and signs in again (address kept), declining the unlock offer. */
    private fun signOutAndInAgain() {
        server.on("DELETE", "/api/v1/me/tokens/42", FakeServer.noContent())
        openSettings()
        app.clickTag(SettingsTags.SIGN_OUT)
        confirmSignOut()
        app.await(app.en(TextKeys.ANDROID_LOGIN_SIGNED_OUT))
        val me = ServerJson.me(permissions = listOf("MEALPLAN_WRITE"), language = "en")
        server.on("POST", "/api/v1/auth/tokens", FakeServer.json(200, ServerJson.tokenSignIn(me = me)))
        compose.onNodeWithTag(SignInTags.USERNAME).performTextInput("alex")
        compose.onNodeWithTag(SignInTags.PASSWORD).performTextInput("secret")
        app.clickTag(SignInTags.SUBMIT)
        app.click(app.en(TextKeys.ANDROID_UNLOCK_OFFER_DECLINE))
        app.await(app.en(TextKeys.ANDROID_START_WELCOME, "Alex Example"))
    }

    @Test
    fun `N4 a link the app was started with while signed out opens neither at sign-in nor after the next sign-in`() {
        signIn(permissions = listOf("MEALPLAN_WRITE")) { app.launchWithLink("grocman:p:42") }
        compose.onNodeWithTag(TestCookingFeature.SCREEN_TAG).assertDoesNotExist()

        signOutAndInAgain()

        compose.onNodeWithTag(TestCookingFeature.SCREEN_TAG).assertDoesNotExist()
    }

    @Test
    fun `N4 a link the app was started with while signed out is dropped, also after recreating and signing in again`() {
        signIn(permissions = listOf("MEALPLAN_WRITE")) {
            app.launchWithLink("grocman:p:42")
            app.awaitTag(SignInTags.ADDRESS)
            app.scenario!!.recreate()
        }
        compose.onNodeWithTag(TestCookingFeature.SCREEN_TAG).assertDoesNotExist()

        signOutAndInAgain()

        compose.onNodeWithTag(TestCookingFeature.SCREEN_TAG).assertDoesNotExist()
    }

    @Test
    fun `N4 a link arriving while signed out is dropped`() {
        signIn(permissions = listOf("MEALPLAN_WRITE"))
        server.on("DELETE", "/api/v1/me/tokens/42", FakeServer.noContent())
        openSettings()
        app.clickTag(SettingsTags.SIGN_OUT)
        confirmSignOut()
        app.await(app.en(TextKeys.ANDROID_LOGIN_SIGNED_OUT))

        deliverLink("grocman:p:42")
        val me = ServerJson.me(permissions = listOf("MEALPLAN_WRITE"), language = "en")
        server.on("POST", "/api/v1/auth/tokens", FakeServer.json(200, ServerJson.tokenSignIn(me = me)))
        // The address is kept after sign-out; only user name and password are entered again.
        compose.onNodeWithTag(SignInTags.USERNAME).performTextInput("alex")
        compose.onNodeWithTag(SignInTags.PASSWORD).performTextInput("secret")
        app.clickTag(SignInTags.SUBMIT)
        app.click(app.en(TextKeys.ANDROID_UNLOCK_OFFER_DECLINE))

        app.await(app.en(TextKeys.ANDROID_START_WELCOME, "Alex Example"))
        compose.onNodeWithTag(TestCookingFeature.SCREEN_TAG).assertDoesNotExist()
    }

    @Test
    fun `H1 A00_1 the back stack and unsaved input survive recreating the activity`() {
        signIn(permissions = listOf("MEALPLAN_WRITE"))
        app.click(app.en(TextKeys.ANDROID_NAV_COOKING))
        app.clickTag(TestCookingFeature.OPEN_NOTE_TAG)
        app.awaitTag(TestCookingFeature.NOTE_TAG).performTextInput("Half the salt")

        app.scenario!!.recreate()

        app.awaitTag(TestCookingFeature.NOTE_TAG).assertTextEquals("Half the salt")
        // The back stack too: back leads to the cooking screen the note was opened from.
        compose.runOnIdle { app.scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() } }
        app.awaitTag(TestCookingFeature.SCREEN_TAG)
    }

    @Test
    fun `A00_11 a short absence needs no unlock`() {
        signIn(acceptUnlock = true)

        visibility.background()
        clock.advanceMinutes(4)
        visibility.foreground()
        compose.waitForIdle()

        assertTrue(app.isShown(app.en(TextKeys.ANDROID_START_WELCOME, "Alex Example")))
    }

    @Test
    fun `A00_11 from the lock screen back to the password sign-in`() {
        signIn(acceptUnlock = true)
        authenticator.nextOutcome = Answer.CANCEL
        visibility.background()
        clock.advanceMinutes(5)
        visibility.foreground()

        app.click(app.en(TextKeys.ANDROID_UNLOCK_SIGN_IN_INSTEAD))

        app.await(app.en(TextKeys.ANDROID_LOGIN_INTRO))
    }

    @Test
    fun `A00_5 switching the language changes every visible text at once`() {
        server.on("PATCH", "/api/v1/me", FakeServer.json(200, ServerJson.me(language = "de", version = 4)), always = true)
        signIn()
        openSettings()

        app.click(app.en(TextKeys.ANDROID_LOGIN_LANGUAGE))
        app.click("Deutsch")

        app.await(app.de(TextKeys.ANDROID_SETTINGS_TITLE))
        app.await(app.de(TextKeys.ANDROID_NAV_MORE))
        app.await(app.de(TextKeys.ANDROID_SETTINGS_SIGN_OUT))
        assertFalse(app.isShown(app.en(TextKeys.ANDROID_SETTINGS_TITLE)))
        assertEquals("de", runBlocking { settings.current().language })
        assertTrue(server.requestsTo("PATCH", "/api/v1/me").any { it.body!!.utf8().contains("\"language\":\"de\"") })
    }

    @Test
    fun `A01_6 sign-out revokes the token and returns to the sign-in`() {
        signIn()
        server.on("DELETE", "/api/v1/me/tokens/42", FakeServer.noContent())
        openSettings()

        app.await(server.address.value)
        app.await(app.en(TextKeys.ANDROID_SETTINGS_USER_VALUE, "Alex Example", "alex"))
        app.clickTag(SettingsTags.SIGN_OUT)
        app.await(app.en(TextKeys.ANDROID_SETTINGS_SIGN_OUT_CONFIRM_TEXT))
        confirmSignOut()

        app.await(app.en(TextKeys.ANDROID_LOGIN_SIGNED_OUT))
        assertEquals(1, server.requestsTo("DELETE", "/api/v1/me/tokens/42").size)
    }

    @Test
    fun `A01_6 sign-out without connection says the token must be revoked on the web`() {
        signIn()
        server.on("DELETE", "/api/v1/me/tokens/42", FakeServer.problem(503, "UNAVAILABLE"))
        openSettings()

        app.clickTag(SettingsTags.SIGN_OUT)
        confirmSignOut()

        app.await(app.en(TextKeys.ANDROID_LOGIN_SIGNED_OUT_OFFLINE, "Example Phone 1"))
    }

    @Test
    fun `A00_9 the colour scheme can be fixed in the settings`() {
        signIn()
        openSettings()

        app.click(app.en(TextKeys.ANDROID_SETTINGS_COLOR_SCHEME_DARK))

        compose.waitUntil(5_000) { selected(app.en(TextKeys.ANDROID_SETTINGS_COLOR_SCHEME_DARK)) }
        assertEquals(ColorSchemeChoice.DARK, runBlocking { settings.current().colorScheme })
    }

    @Test
    fun `A01_6 A00_11 unlocking and the lock time in the settings`() {
        signIn()
        openSettings()

        app.clickTag(SettingsTags.UNLOCK_SWITCH)
        app.await(app.en(TextKeys.ANDROID_SETTINGS_LOCK_AFTER))
        compose.onNodeWithTag(SettingsTags.UNLOCK_SWITCH).assertIsOn()
        assertTrue(selected(app.en(TextKeys.ANDROID_SETTINGS_LOCK_AFTER_MINUTES, "5")))
        app.click(app.en(TextKeys.ANDROID_SETTINGS_LOCK_AFTER_MINUTES, "15"))
        compose.waitUntil(5_000) { selected(app.en(TextKeys.ANDROID_SETTINGS_LOCK_AFTER_MINUTES, "15")) }
        assertEquals(LockDelay.FIFTEEN_MINUTES, runBlocking { settings.current().lockDelay })
    }

    @Test
    fun `A01_2 a rejected token returns to the sign-in and says why`() {
        signIn()
        server.on("PATCH", "/api/v1/me", FakeServer.problem(401, "UNAUTHENTICATED"))
        openSettings()

        app.click(app.en(TextKeys.ANDROID_LOGIN_LANGUAGE))
        app.click("Deutsch")

        app.await(app.de(TextKeys.ANDROID_LOGIN_SESSION_ENDED))
    }

    private fun selected(label: String): Boolean =
        compose.onAllNodes(hasText(label) and isSelected()).fetchSemanticsNodes().isNotEmpty()

    private fun confirmSignOut() {
        compose.onNode(hasText(app.en(TextKeys.ANDROID_SETTINGS_SIGN_OUT)) and hasAnyAncestor(isDialog())).performClick()
    }
}
