package de.tiktak.grocman.ui

import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import de.tiktak.grocman.core.i18n.generated.TextKeys
import de.tiktak.grocman.core.security.UnlockAvailability
import de.tiktak.grocman.feature.login.ui.SignInTags
import de.tiktak.grocman.feature.password.ui.PasswordChangeTags
import de.tiktak.grocman.testing.AppDriver
import de.tiktak.grocman.testing.FakeDeviceAuthenticator
import de.tiktak.grocman.testing.FakeServer
import de.tiktak.grocman.testing.ServerJson
import javax.inject.Inject
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** A01.1 / W01.2 / Q-SEC-4 / W01.3: the sign-in on the real app (Robolectric, D7). */
@HiltAndroidTest
@RunWith(AndroidJUnit4::class)
@Config(application = HiltTestApplication::class)
class SignInFlowTest {

    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createEmptyComposeRule()

    @Inject
    lateinit var authenticator: FakeDeviceAuthenticator

    private val server = FakeServer()
    private lateinit var app: AppDriver

    @Before
    fun setUp() {
        hilt.inject()
        app = AppDriver(compose, server)
    }

    @After
    fun tearDown() = app.close()

    private fun prepare(me: String = ServerJson.me()) {
        server.on("POST", "/api/v1/auth/tokens", FakeServer.json(200, ServerJson.tokenSignIn(me = me)))
        server.on("GET", "/api/v1/me", FakeServer.json(200, me), always = true)
        server.on("PATCH", "/api/v1/me", FakeServer.json(200, me), always = true)
        server.on("GET", "/api/v1/i18n/en", FakeServer.json(200, "{}"), always = true)
    }

    @Test
    fun `A01_1 sign-in, unlock offer declined, start screen with the user's name`() {
        prepare()
        app.launch()
        app.await(app.en(TextKeys.ANDROID_LOGIN_INTRO))

        app.signIn()
        // The fake server speaks plain HTTP: the note is shown (A01.1 decision).
        app.await(app.en(TextKeys.ANDROID_LOGIN_INSECURE_NOTE))

        app.await(app.en(TextKeys.ANDROID_UNLOCK_OFFER_TITLE))
        app.click(app.en(TextKeys.ANDROID_UNLOCK_OFFER_DECLINE))
        app.await(app.en(TextKeys.ANDROID_START_WELCOME, "Alex Example"))
    }

    @Test
    fun `A00_11 without biometrics the offer is skipped`() {
        authenticator.availability = UnlockAvailability.NOT_SET_UP
        prepare()
        app.launch()
        app.signIn()
        app.await(app.en(TextKeys.ANDROID_START_WELCOME, "Alex Example"))
    }

    @Test
    fun `W01_2 wrong credentials are reported without naming the wrong part`() {
        server.on("POST", "/api/v1/auth/tokens", FakeServer.problem(401, "INVALID_CREDENTIALS"))
        app.launch()
        app.signIn(password = "wrong")
        app.await(app.en(TextKeys.ANDROID_LOGIN_ERROR_INVALID_CREDENTIALS))
    }

    @Test
    fun `Q-SEC-4 the lock-out shows the waiting time`() {
        server.on("POST", "/api/v1/auth/tokens", FakeServer.problem(429, "LOGIN_LOCKED", headers = mapOf("Retry-After" to "300")))
        app.launch()
        app.signIn()
        app.await(app.en(TextKeys.ANDROID_LOGIN_ERROR_LOCKED, "5"))
    }

    @Test
    fun `A01_1 empty fields are marked`() {
        app.launch()
        app.clickTag(SignInTags.SUBMIT)
        app.await(app.en(TextKeys.ANDROID_LOGIN_ERROR_REQUIRED))
    }

    @Test
    fun `W01_3 a pending password change comes first, then the app continues`() {
        prepare(ServerJson.me(mustChangePassword = true))
        app.launch()
        app.signIn(password = "initial")
        app.await(app.en(TextKeys.ANDROID_PASSWORD_INTRO))

        server.on("PUT", "/api/v1/me/password", FakeServer.noContent())
        server.on("GET", "/api/v1/me", FakeServer.json(200, ServerJson.me()))
        app.awaitTag(PasswordChangeTags.CURRENT).performTextInput("initial")
        app.awaitTag(PasswordChangeTags.NEW).performTextInput("a long new password")
        app.awaitTag(PasswordChangeTags.REPEAT).performTextInput("a long new password")
        app.click(app.en(TextKeys.ANDROID_PASSWORD_SUBMIT))

        app.await(app.en(TextKeys.ANDROID_UNLOCK_OFFER_TITLE))
    }
}
