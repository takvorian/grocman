package de.tiktak.grocman.core.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController
import androidx.navigation.NavDeepLink
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import de.tiktak.grocman.core.navigation.ui.PermissionGuard

/**
 * Where a feature adds its screens (A00.8, Q-SEC-7). Every screen is guarded by the permission of the feature's
 * [entry], the same rule that fills the bar and "More": a destination the user may not use shows the "no access"
 * screen instead, whether it is reached by the bar, `navigate()` or a deep link, and a permission removed at the next
 * `/me` refresh takes effect at once for the open screen too. Features never call `composable` on the graph directly.
 */
class FeatureGraph(val builder: NavGraphBuilder, val navController: NavController, val entry: NavigationEntry) {

    inline fun <reified R : Any> screen(
        deepLinks: List<NavDeepLink> = emptyList(),
        noinline content: @Composable (NavBackStackEntry) -> Unit,
    ) {
        val guarded = entry
        builder.composable<R>(deepLinks = deepLinks) { backStackEntry -> PermissionGuard(guarded) { content(backStackEntry) } }
    }
}
