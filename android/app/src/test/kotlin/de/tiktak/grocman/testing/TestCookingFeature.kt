package de.tiktak.grocman.testing

import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.navDeepLink
import androidx.navigation.toRoute
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import de.tiktak.grocman.core.navigation.AppFeature
import de.tiktak.grocman.core.navigation.DeepLinks
import de.tiktak.grocman.core.navigation.NavigationEntry
import de.tiktak.grocman.core.navigation.TopLevelDestination
import de.tiktak.grocman.core.shell.ui.KeepUnlockedWhileShown
import de.tiktak.grocman.core.ui.text
import kotlinx.serialization.Serializable

@Serializable
data class TestCookingRoute(val number: Long = 0)

/**
 * A test-only feature that shows how a later package plugs into the shell (A00.2, A00.8): it fills the Cooking entry
 * of the table, declares a deep link of the project's scheme and keeps the app unlocked while shown (A00.11).
 */
object TestCookingFeature : AppFeature {
    const val SCREEN_TAG = "test.cooking"

    override val entry: NavigationEntry = TopLevelDestination.COOKING
    override val startRoute: Any = TestCookingRoute()

    override fun register(graph: NavGraphBuilder, navController: NavController) {
        graph.composable<TestCookingRoute>(
            deepLinks = listOf(navDeepLink { uriPattern = DeepLinks.SCHEME + ":p:{number}" }),
        ) { entry ->
            KeepUnlockedWhileShown()
            val number = entry.toRoute<TestCookingRoute>().number
            Text(text(TopLevelDestination.COOKING.label) + " " + number, Modifier.testTag(SCREEN_TAG))
        }
    }
}

/** Registers the test feature for every Hilt test, exactly as a real feature registers itself. */
@Module
@InstallIn(SingletonComponent::class)
object TestCookingFeatureModule {
    @Provides
    @IntoSet
    fun cooking(): AppFeature = TestCookingFeature
}
