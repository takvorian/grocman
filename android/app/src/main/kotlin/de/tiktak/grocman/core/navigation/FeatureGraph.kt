package de.tiktak.grocman.core.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavDeepLink
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import de.tiktak.grocman.core.navigation.ui.PermissionGuard
import kotlin.reflect.KClass

/** How a feature moves between destinations (L2): it never holds the navigation controller itself. */
interface Navigator {
    /** Opens [route], a `@Serializable` route of a registered screen. */
    fun navigate(route: Any)

    /** Goes back one step. */
    fun back()
}

/**
 * Where a feature adds its screens (A00.8, Q-SEC-7). Every screen is guarded by the permission of the feature's
 * [entry], the same rule that fills the bar and "More": a destination the user may not use shows the "no access"
 * screen instead, whether it is reached by the bar, `navigate()` or a deep link, and a permission removed at the next
 * `/me` refresh takes effect at once for the open screen too. The graph builder and the navigation controller are
 * private (L2): [screen] is the only way to add a destination, [navigator] the only way to move. Dialog destinations
 * and nested graphs are not offered; a feature that needs one adds a guarded variant here.
 */
class FeatureGraph(private val builder: NavGraphBuilder, navController: NavController, val entry: NavigationEntry) {

    val navigator: Navigator = ControllerNavigator(navController)

    inline fun <reified R : Any> screen(
        deepLinks: List<NavDeepLink> = emptyList(),
        noinline content: @Composable (NavBackStackEntry) -> Unit,
    ) = screen(R::class, deepLinks, content)

    fun <R : Any> screen(route: KClass<R>, deepLinks: List<NavDeepLink>, content: @Composable (NavBackStackEntry) -> Unit) {
        val guarded = entry
        builder.composable(route, deepLinks = deepLinks) { backStackEntry -> PermissionGuard(guarded) { content(backStackEntry) } }
    }

    private class ControllerNavigator(private val controller: NavController) : Navigator {
        override fun navigate(route: Any) = controller.navigate(route)

        override fun back() {
            controller.popBackStack()
        }
    }
}
