package de.tiktak.grocman.ui

import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.tiktak.grocman.core.i18n.Texts
import de.tiktak.grocman.core.security.AppLock
import de.tiktak.grocman.core.shell.ui.LocalKeepUnlocked
import de.tiktak.grocman.core.storage.ColorSchemeChoice
import de.tiktak.grocman.core.ui.LocalTexts
import de.tiktak.grocman.core.ui.theme.GrocmanTheme
import de.tiktak.grocman.testing.FakeClock
import de.tiktak.grocman.testing.TEST_BUILT_IN_TEXTS
import de.tiktak.grocman.testing.TestCookingFeature
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** A00.9 colour scheme and the deep-link pattern a feature declares (FM-QR-1, A00.11 hook). */
@RunWith(AndroidJUnit4::class)
class ThemeAndNavigationTest {

    @get:Rule
    val compose = createComposeRule()

    private var background: Color = Color.Unspecified

    private fun backgroundOf(choice: ColorSchemeChoice) {
        compose.setContent { GrocmanTheme(choice) { background = MaterialTheme.colorScheme.background } }
        compose.waitForIdle()
    }

    @Test
    fun `A00_9 dark scheme when fixed to dark`() {
        backgroundOf(ColorSchemeChoice.DARK)
        assertTrue(background.luminance() < 0.1f)
    }

    @Test
    fun `A00_9 light scheme when fixed to light`() {
        backgroundOf(ColorSchemeChoice.LIGHT)
        assertTrue(background.luminance() > 0.8f)
    }

    @Test
    @Config(qualifiers = "night")
    fun `A00_9 the system scheme follows the system, here dark`() {
        backgroundOf(ColorSchemeChoice.SYSTEM)
        assertTrue(background.luminance() < 0.1f)
    }

    @Test
    @Config(qualifiers = "notnight")
    fun `A00_9 the system scheme follows the system, here light`() {
        backgroundOf(ColorSchemeChoice.SYSTEM)
        assertFalse(background.luminance() < 0.1f)
    }

    @Test
    fun `FM-QR-1 a feature's deep link of the grocman scheme opens its screen, which keeps the app unlocked`() {
        val lock = AppLock(FakeClock())
        lateinit var navController: NavHostController
        compose.setContent {
            navController = rememberNavController()
            CompositionLocalProvider(
                LocalTexts provides Texts("en", emptyMap(), emptyMap(), TEST_BUILT_IN_TEXTS),
                LocalKeepUnlocked provides lock::keepUnlocked,
            ) {
                NavHost(navController, startDestination = TestCookingFeature.startRoute) {
                    TestCookingFeature.register(this, navController)
                }
            }
        }

        compose.runOnIdle { navController.navigate(Uri.parse("grocman:p:42")) }

        compose.onNodeWithTag(TestCookingFeature.SCREEN_TAG).assertTextEquals("android.nav.cooking 42")
        assertTrue(lock.isKeptUnlocked)
    }
}
