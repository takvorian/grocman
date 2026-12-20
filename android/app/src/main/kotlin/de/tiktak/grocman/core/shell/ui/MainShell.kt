package de.tiktak.grocman.core.shell.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import de.tiktak.grocman.core.shell.PendingLink
import de.tiktak.grocman.core.shell.TopBarState
import androidx.compose.ui.platform.LocalContext
import android.content.ContextWrapper
import androidx.compose.runtime.remember
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import de.tiktak.grocman.core.navigation.AppFeature
import de.tiktak.grocman.core.navigation.FeatureGraph
import de.tiktak.grocman.core.navigation.MoreEntry
import de.tiktak.grocman.core.navigation.Navigation
import de.tiktak.grocman.core.navigation.TopLevelDestination
import de.tiktak.grocman.core.ui.text

/** Test tag of the bottom navigation (and the rail in landscape). */
const val NAVIGATION_TAG = "shell.navigation"

/**
 * The signed-in app: the bottom navigation of A00.2 (in landscape a rail at the side, A00.9) with the entries the user
 * may see (A00.8), and the screens of the registered features.
 */
@Composable
fun MainShell(navController: NavHostController = rememberDetachedNavController()) {
    val features = LocalFeatures.current
    val user = LocalUser.current
    val destinations = Navigation.visible(TopLevelDestination.entries, features, user.permissions)
    val start = Navigation.featureFor(TopLevelDestination.START, features) ?: return
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val topBar = remember { TopBarState() }
    val pendingLink = LocalPendingLink.current
    LaunchedEffect(navController, pendingLink) {
        pendingLink.latest.collect { if (it != null) pendingLink.take()?.let(navController::handleDeepLink) }
    }
    val content: @Composable (Modifier) -> Unit = { modifier ->
        CompositionLocalProvider(LocalTopBar provides topBar) {
            NavHost(navController, startDestination = start.startRoute, modifier = modifier) {
                features.forEach { it.register(FeatureGraph(this, navController, it.entry)) }
            }
        }
    }
    if (landscape) {
        Row(Modifier.fillMaxSize()) {
            NavigationRail(Modifier.testTag(NAVIGATION_TAG)) {
                destinations.forEach { destination -> RailItem(destination, features, navController) }
            }
            Column(Modifier.fillMaxSize()) {
                ShellTopBar(topBar)
                content(Modifier.fillMaxSize())
            }
        }
    } else {
        Scaffold(
            topBar = { ShellTopBar(topBar) },
            bottomBar = {
                NavigationBar(Modifier.testTag(NAVIGATION_TAG)) {
                    destinations.forEach { destination -> BarItem(destination, features, navController) }
                }
            },
        ) { padding -> content(Modifier.padding(padding)) }
    }
}

@Composable
private fun RowScope.BarItem(
    destination: TopLevelDestination,
    features: Set<AppFeature>,
    navController: NavHostController,
) {
    val feature = Navigation.featureFor(destination, features) ?: return
    NavigationBarItem(
        selected = isSelected(navController, feature, features),
        onClick = { navigateTo(navController, feature) },
        icon = { Icon(painterResource(destination.icon), contentDescription = null) },
        label = { Text(text(destination.label)) },
    )
}

@Composable
private fun RailItem(destination: TopLevelDestination, features: Set<AppFeature>, navController: NavHostController) {
    val feature = Navigation.featureFor(destination, features) ?: return
    NavigationRailItem(
        selected = isSelected(navController, feature, features),
        onClick = { navigateTo(navController, feature) },
        icon = { Icon(painterResource(destination.icon), contentDescription = null) },
        label = { Text(text(destination.label)) },
    )
}

@Composable
private fun isSelected(navController: NavHostController, feature: AppFeature, features: Set<AppFeature>): Boolean {
    val entry by navController.currentBackStackEntryAsState()
    // H8: "More" stays selected while one of its entries (Settings, …) is open.
    val owned = if (feature.entry == TopLevelDestination.MORE) features.filter { it.entry is MoreEntry } + feature else listOf(feature)
    return entry?.destination?.hierarchy?.any { destination -> owned.any { destination.hasRoute(it.startRoute::class) } } == true
}

/** One back stack per tab, as Material navigation expects: switching keeps the state of the other tabs. */
private fun navigateTo(navController: NavHostController, feature: AppFeature) {
    navController.navigate(feature.startRoute) {
        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/**
 * N4: a navigation controller that cannot see the activity. Navigation would otherwise handle the activity's launch
 * intent itself whenever a controller is created (after every sign-out the shell starts with a new one), and open the
 * same link again; links reach the shell only through [PendingLink]. The context keeps the application (view models,
 * resources) but no activity in its chain.
 */
@Composable
private fun rememberDetachedNavController(): NavHostController {
    val context = LocalContext.current
    val detached = remember(context) { ContextWrapper(context.applicationContext) }
    lateinit var controller: NavHostController
    CompositionLocalProvider(LocalContext provides detached) { controller = rememberNavController() }
    return controller
}
