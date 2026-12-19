package de.tiktak.grocman.feature.more.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.clickable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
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
import de.tiktak.grocman.core.navigation.MoreEntry
import de.tiktak.grocman.core.navigation.Navigation
import de.tiktak.grocman.core.navigation.NavigationEntry
import de.tiktak.grocman.core.navigation.TopLevelDestination
import de.tiktak.grocman.core.shell.ui.LocalFeatures
import de.tiktak.grocman.core.shell.ui.LocalUser
import de.tiktak.grocman.core.ui.components.ScreenColumn
import de.tiktak.grocman.core.ui.components.ScreenTitle
import de.tiktak.grocman.core.ui.components.TouchTarget
import de.tiktak.grocman.core.ui.text
import kotlinx.serialization.Serializable

@Serializable
data object MoreRoute

/** The "More" tab (A00.2): the entries of [MoreEntry] that exist and that the user may see (A00.8). */
object MoreFeature : AppFeature {
    override val entry: NavigationEntry = TopLevelDestination.MORE
    override val startRoute: Any = MoreRoute

    override fun register(graph: NavGraphBuilder, navController: NavController) {
        graph.composable<MoreRoute> { MoreScreen(onOpen = { navController.navigate(it.startRoute) }) }
    }
}

@Composable
fun MoreScreen(onOpen: (AppFeature) -> Unit) {
    val features = LocalFeatures.current
    val entries = Navigation.visible(MoreEntry.entries, features, LocalUser.current.permissions)
    ScreenColumn(insets = false) {
        ScreenTitle(text(TextKeys.ANDROID_MORE_TITLE))
        entries.forEach { entry ->
            val feature = Navigation.featureFor(entry, features) ?: return@forEach
            ListItem(
                leadingContent = { Icon(painterResource(entry.icon), contentDescription = null) },
                modifier = Modifier.heightIn(min = TouchTarget).clickable(role = Role.Button) { onOpen(feature) },
            ) { Text(text(entry.label)) }
        }
    }
}

@Module
@InstallIn(SingletonComponent::class)
object MoreFeatureModule {
    @Provides
    @IntoSet
    fun moreFeature(): AppFeature = MoreFeature
}
