package de.tiktak.grocman.ui

import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import de.tiktak.grocman.core.i18n.generated.TextKeys
import de.tiktak.grocman.testing.AppDriver
import de.tiktak.grocman.testing.FakeAppVisibility
import de.tiktak.grocman.testing.FakeClock
import de.tiktak.grocman.testing.FakeDeviceAuthenticator
import de.tiktak.grocman.testing.FakeDeviceAuthenticator.Answer
import de.tiktak.grocman.testing.FakeServer
import de.tiktak.grocman.testing.ServerJson
import de.tiktak.grocman.testing.TestCookingFeature
import javax.inject.Inject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * N2 / A00.11 on Android 8–11 (API 26–30): there Back on the root activity finishes it instead of moving the task to
 * the background, so only the lock screen's own Back handler keeps the session's screen state.
 */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class, sdk = [30])
class LockedBackOnOlderAndroidTest {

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

    private val server = FakeServer()
    private lateinit var app: AppDriver

    @Before
    fun setUp() {
        hilt.inject()
        app = AppDriver(compose, server)
    }

    @After
    fun tearDown() = app.close()

    @Test
    fun `N2 A00_11 on API 30 Back while locked keeps the activity, the destination and its input`() {
        val me = ServerJson.me(permissions = listOf("MEALPLAN_WRITE"), language = "en")
        server.on("POST", "/api/v1/auth/tokens", FakeServer.json(200, ServerJson.tokenSignIn(me = me)))
        server.on("GET", "/api/v1/me", FakeServer.json(200, me), always = true)
        server.on("GET", "/api/v1/i18n/en", FakeServer.json(200, "{}"), always = true)
        server.on("GET", "/api/v1/i18n/languages", FakeServer.json(200, ServerJson.languages("en" to "English")), always = true)
        app.launch()
        app.signIn()
        app.click(app.en(TextKeys.ANDROID_UNLOCK_OFFER_ACCEPT))
        app.click(app.en(TextKeys.ANDROID_NAV_COOKING))
        app.clickTag(TestCookingFeature.OPEN_NOTE_TAG)
        app.awaitTag(TestCookingFeature.NOTE_TAG).performTextInput("Half the salt")
        authenticator.nextOutcome = Answer.CANCEL
        visibility.background()
        clock.advanceMinutes(5)
        visibility.foreground()
        app.await(app.en(TextKeys.ANDROID_UNLOCK_FAILED))

        compose.runOnIdle { app.scenario!!.onActivity { it.onBackPressedDispatcher.onBackPressed() } }

        compose.runOnIdle { app.scenario!!.onActivity { assertFalse(it.isFinishing) } }
        assertEquals(Lifecycle.State.RESUMED, app.scenario!!.state)
        authenticator.nextOutcome = Answer.UNLOCK
        app.click(app.en(TextKeys.ANDROID_UNLOCK_BUTTON))
        app.awaitTag(TestCookingFeature.NOTE_TAG).assertTextEquals("Half the salt")
    }
}
