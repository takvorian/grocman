package de.tiktak.grocman.core.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavDeepLink
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import androidx.navigation.navOptions
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.flow.StateFlow
import de.tiktak.grocman.core.navigation.ui.PermissionGuard
import kotlin.reflect.KClass

/** How a feature moves between destinations (L2): it never holds the navigation controller itself. */
interface Navigator {
    /** Opens [route], a `@Serializable` route of a registered screen, changing the back stack as [options] say. */
    fun navigate(route: Any, options: NavigationOptions = NavigationOptions())

    /** Opens [route] instead of the current screen: Back then leads to the screen before it (scanner → booking). */
    fun replace(route: Any)

    /** Goes back one step. */
    fun back()

    /**
     * Goes back one step and hands [value] to the screen below, which reads it with [ScreenResults]. The value is kept
     * in that screen's saved state: it survives locking and recreating the activity. [T] must be storable in a
     * `Bundle` (text, numbers, booleans, their arrays).
     */
    fun <T : Any> backWithResult(key: ResultKey<T>, value: T)
}

/** How [Navigator.navigate] changes the back stack. */
data class NavigationOptions(val popUpTo: PopUpTo? = null, val singleTop: Boolean = false)

/** Removes the screens above the newest screen of [route] (and that screen too with [inclusive]) before navigating. */
data class PopUpTo(val route: KClass<*>, val inclusive: Boolean = false)

/** The name of a result a screen hands back to the one below it. */
data class ResultKey<T : Any>(val name: String)

/** The results handed back to one screen (its own saved state). */
class ScreenResults internal constructor(private val handle: SavedStateHandle) {
    /** The latest value for [key], or `null`; it stays until [consume]. */
    fun <T : Any> latest(key: ResultKey<T>): StateFlow<T?> = handle.getStateFlow(key.name, null)

    /** Forgets the value for [key] once the screen has used it. */
    fun consume(key: ResultKey<*>) {
        handle.remove<Any>(key.name)
    }
}

/** The results handed back to the screen of this entry. */
fun NavBackStackEntry.results(): ScreenResults = ScreenResults(savedStateHandle)

internal fun navOptionsOf(options: NavigationOptions): NavOptions = navOptions {
    launchSingleTop = options.singleTop
    options.popUpTo?.let { target -> popUpTo(target.route) { inclusive = target.inclusive } }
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
        override fun navigate(route: Any, options: NavigationOptions) = controller.navigate(route, navOptionsOf(options))

        override fun replace(route: Any) {
            val current = controller.currentDestination?.id ?: return controller.navigate(route)
            controller.navigate(route, navOptions { popUpTo(current) { inclusive = true } })
        }

        override fun back() {
            controller.popBackStack()
        }

        override fun <T : Any> backWithResult(key: ResultKey<T>, value: T) {
            controller.previousBackStackEntry?.savedStateHandle?.set(key.name, value)
            controller.popBackStack()
        }
    }
}
