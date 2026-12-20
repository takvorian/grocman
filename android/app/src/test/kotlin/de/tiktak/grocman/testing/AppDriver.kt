package de.tiktak.grocman.testing

import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import de.tiktak.grocman.MainActivity
import de.tiktak.grocman.core.i18n.Placeholders
import de.tiktak.grocman.core.i18n.TextKey
import de.tiktak.grocman.feature.login.ui.SignInTags

/** Drives the real app in Robolectric: texts as the backend files define them, the fake server, the fakes. */
class AppDriver(private val compose: ComposeTestRule, val server: FakeServer) {

    private val english = BackendTexts.texts("en")
    private val german = BackendTexts.texts("de")
    var scenario: ActivityScenario<MainActivity>? = null

    fun launch(): AppDriver {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        return this
    }

    /** Starts the app from a link, as Android does for `grocman:` URIs (N4). */
    fun launchWithLink(uri: String): AppDriver {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri), ApplicationProvider.getApplicationContext(), MainActivity::class.java)
        scenario = ActivityScenario.launch(intent)
        return this
    }

    fun en(key: TextKey, vararg arguments: String) = Placeholders.fill(english.getValue(key.value), arguments.asList())

    fun de(key: TextKey, vararg arguments: String) = Placeholders.fill(german.getValue(key.value), arguments.asList())

    /** Waits until [text] is shown (answers of the fake server arrive on other threads). */
    fun await(text: String): SemanticsNodeInteraction {
        compose.waitUntil(TIMEOUT_MILLIS) { compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }
        return compose.onNode(hasText(text))
    }

    fun awaitTag(tag: String): SemanticsNodeInteraction {
        compose.waitUntil(TIMEOUT_MILLIS) { compose.onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty() }
        return compose.onNodeWithTag(tag)
    }

    fun click(text: String) {
        compose.waitUntil(TIMEOUT_MILLIS) { compose.onAllNodes(hasText(text) and hasClickAction()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasText(text) and hasClickAction()).scrolledTo().performClick()
    }

    fun clickTag(tag: String) {
        awaitTag(tag).scrolledTo().performClick()
    }

    /** Scrolls the node into view when it sits in a scrolling column; navigation bars and dialogs do not scroll. */
    private fun SemanticsNodeInteraction.scrolledTo(): SemanticsNodeInteraction = apply { runCatching { performScrollTo() } }

    fun isShown(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    fun signIn(username: String = "alex", password: String = "secret") {
        awaitTag(SignInTags.ADDRESS).performTextInput(server.address.value)
        compose.onNodeWithTag(SignInTags.USERNAME).performTextInput(username)
        compose.onNodeWithTag(SignInTags.PASSWORD).performTextInput(password)
        clickTag(SignInTags.SUBMIT)
    }

    fun close() {
        scenario?.close()
        server.close()
    }

    private companion object {
        const val TIMEOUT_MILLIS = 10_000L
    }
}
