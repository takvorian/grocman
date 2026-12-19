package de.tiktak.grocman.ui

import android.net.Uri
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.tiktak.grocman.core.i18n.Texts
import de.tiktak.grocman.core.navigation.FeatureGraph
import de.tiktak.grocman.core.navigation.ui.NO_ACCESS_TAG
import de.tiktak.grocman.core.security.AppLock
import de.tiktak.grocman.core.security.Permission
import de.tiktak.grocman.core.session.UserProfile
import de.tiktak.grocman.core.shell.ui.LocalUser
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
import kotlinx.serialization.Serializable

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
        val navController = showCookingFeature(lock, mutableStateOf(userWith(Permission.MEALPLAN_WRITE)))

        compose.runOnIdle { navController.navigate(Uri.parse("grocman:p:42")) }

        compose.onNodeWithTag(TestCookingFeature.SCREEN_TAG).assertTextEquals("android.nav.cooking 42")
        assertTrue(lock.isKeptUnlocked)
    }

    @Test
    fun `L2 A00_8 Q-SEC-7 a deep link to a forbidden destination shows no access, a removed permission closes the open screen`() {
        val lock = AppLock(FakeClock())
        val user = mutableStateOf(userWith(Permission.RECIPE_READ))
        val navController = showCookingFeature(lock, user, start = TestGuardStartRoute)

        compose.runOnIdle { navController.navigate(Uri.parse("grocman:p:7")) }
        compose.onNodeWithTag(NO_ACCESS_TAG).assertExists()
        compose.onNodeWithTag(TestCookingFeature.SCREEN_TAG).assertDoesNotExist()
        assertFalse(lock.isKeptUnlocked)

        compose.runOnIdle { user.value = userWith(Permission.MEALPLAN_WRITE) }
        compose.onNodeWithTag(TestCookingFeature.SCREEN_TAG).assertTextEquals("android.nav.cooking 7")

        compose.runOnIdle { user.value = userWith() }
        compose.onNodeWithTag(NO_ACCESS_TAG).assertExists()
        compose.onNodeWithTag(TestCookingFeature.SCREEN_TAG).assertDoesNotExist()
    }

    private fun showCookingFeature(lock: AppLock, user: MutableState<UserProfile>, start: Any = TestCookingFeature.startRoute): NavHostController {
        lateinit var navController: NavHostController
        compose.setContent {
            navController = rememberNavController()
            CompositionLocalProvider(
                LocalTexts provides Texts("en", emptyMap(), emptyMap(), TEST_BUILT_IN_TEXTS),
                LocalKeepUnlocked provides lock::keepUnlocked,
                LocalUser provides user.value,
            ) {
                NavHost(navController, startDestination = start) {
                    composable<TestGuardStartRoute> { }
                    TestCookingFeature.register(FeatureGraph(this, navController, TestCookingFeature.entry))
                }
            }
        }
        return navController
    }

    private fun userWith(vararg permissions: Permission) =
        UserProfile(1, "alex", "Alex", null, 1, permissions.toSet(), mustChangePassword = false)
}

@Serializable
data object TestGuardStartRoute
