package de.tiktak.grocman.feature.start.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import de.tiktak.grocman.core.i18n.generated.TextKeys
import de.tiktak.grocman.core.navigation.AppFeature
import de.tiktak.grocman.core.navigation.NavigationEntry
import de.tiktak.grocman.core.navigation.TopLevelDestination
import de.tiktak.grocman.core.shell.ui.LocalUser
import de.tiktak.grocman.core.ui.components.ScreenColumn
import de.tiktak.grocman.core.ui.components.ScreenTitle
import de.tiktak.grocman.core.ui.text
import kotlinx.serialization.Serializable

@Serializable
data object StartRoute

/** The start tab (A00.2). The tiles of A01.3 follow with the features they open. */
object StartFeature : AppFeature {
    override val entry: NavigationEntry = TopLevelDestination.START
    override val startRoute: Any = StartRoute

    override fun register(graph: NavGraphBuilder, navController: NavController) {
        graph.composable<StartRoute> { StartScreen() }
    }
}

@Composable
fun StartScreen() {
    ScreenColumn(insets = false) {
        ScreenTitle(text(TextKeys.ANDROID_START_WELCOME, LocalUser.current.displayName))
        Text(text(TextKeys.ANDROID_START_INTRO), style = MaterialTheme.typography.bodyLarge)
    }
}

@Module
@InstallIn(SingletonComponent::class)
object StartFeatureModule {
    @Provides
    @IntoSet
    fun startFeature(): AppFeature = StartFeature
}
