package de.tiktak.grocman.core.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import de.tiktak.grocman.core.security.Permission

/**
 * A feature of the app. It fills one [NavigationEntry] of the table, adds its screens to the navigation graph and
 * declares its deep links there (`composable<Route>(deepLinks = …)`). Features register themselves with Hilt:
 * `@Provides @IntoSet fun feature(): AppFeature`. The shell shows the entry only when the feature exists and the user
 * holds the entry's permission (A00.8).
 */
interface AppFeature {
    val entry: NavigationEntry

    /** The route of the feature's first screen, a `@Serializable` object or class. */
    val startRoute: Any

    fun register(graph: NavGraphBuilder, navController: NavController)
}

/** Which entries the user sees (A00.2, A00.8): the table's order, only filled entries, only with permission. */
object Navigation {

    fun <E : NavigationEntry> visible(table: List<E>, features: Collection<AppFeature>, permissions: Set<Permission>): List<E> =
        table.filter { entry -> featureFor(entry, features) != null && isPermitted(entry, permissions) }

    fun featureFor(entry: NavigationEntry, features: Collection<AppFeature>): AppFeature? =
        features.firstOrNull { it.entry == entry }

    private fun isPermitted(entry: NavigationEntry, permissions: Set<Permission>): Boolean =
        entry.requiredPermission.let { it == null || it in permissions }
}
