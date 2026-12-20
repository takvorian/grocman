package de.tiktak.grocman.core.shell.ui

import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import de.tiktak.grocman.R
import de.tiktak.grocman.core.i18n.generated.TextKeys
import de.tiktak.grocman.core.shell.TopBarAction
import de.tiktak.grocman.core.shell.TopBarContent
import de.tiktak.grocman.core.shell.TopBarState
import de.tiktak.grocman.core.ui.text

/** Test tag of the shell's top app bar. */
const val TOP_BAR_TAG = "shell.topBar"

/** The top bar of the shell; screens fill it with [TopBar]. */
val LocalTopBar = staticCompositionLocalOf { TopBarState() }

/**
 * Declares the top bar of the calling screen (H8): title, an optional back arrow and the screen's actions. The shell
 * owns and draws the bar; a screen without this call has none.
 */
@Composable
fun TopBar(title: String, onBack: (() -> Unit)? = null, actions: List<TopBarAction> = emptyList()) {
    val state = LocalTopBar.current
    val owner = remember { Any() }
    // Written after the composition (H8: never state writes during composition).
    SideEffect { state.show(owner, TopBarContent(title, onBack, actions)) }
    DisposableEffect(owner) { onDispose { state.clear(owner) } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShellTopBar(state: TopBarState) {
    val content = state.content ?: return
    val title = content.title
    CenterAlignedTopAppBar(
        title = { Text(title) },
        navigationIcon = {
            content.onBack?.let { back ->
                IconButton(onClick = back) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = text(TextKeys.ANDROID_COMMON_BACK))
                }
            }
        },
        actions = {
            content.actions.forEach { action ->
                IconButton(onClick = action.onClick) { Icon(painterResource(action.icon), contentDescription = action.label) }
            }
        },
        modifier = Modifier.testTag(TOP_BAR_TAG),
    )
}
