package de.tiktak.grocman.core.shell.ui

import androidx.annotation.DrawableRes
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import de.tiktak.grocman.R
import de.tiktak.grocman.core.i18n.generated.TextKeys
import de.tiktak.grocman.core.ui.text

/** Test tag of the shell's top app bar. */
const val TOP_BAR_TAG = "shell.topBar"

/** An action a screen puts into the shell's top bar (A00.4 scanner, the notification bell of A01, …). */
data class TopBarAction(val label: String, @param:DrawableRes val icon: Int, val onClick: () -> Unit)

/** What the shell's top bar shows; set by the screen on display through [TopBar]. */
@Stable
class TopBarState {
    internal var owner: Any? by mutableStateOf(null)
    internal var title: String? by mutableStateOf(null)
    internal var onBack: (() -> Unit)? by mutableStateOf(null)
    internal var actions: List<TopBarAction> by mutableStateOf(emptyList())
}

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
    state.owner = owner
    state.title = title
    state.onBack = onBack
    state.actions = actions
    DisposableEffect(owner) {
        onDispose {
            if (state.owner === owner) {
                state.owner = null
                state.title = null
                state.onBack = null
                state.actions = emptyList()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShellTopBar(state: TopBarState) {
    val title = state.title ?: return
    CenterAlignedTopAppBar(
        title = { Text(title) },
        navigationIcon = {
            state.onBack?.let { back ->
                IconButton(onClick = back) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = text(TextKeys.ANDROID_COMMON_BACK))
                }
            }
        },
        actions = {
            state.actions.forEach { action ->
                IconButton(onClick = action.onClick) { Icon(painterResource(action.icon), contentDescription = action.label) }
            }
        },
        modifier = Modifier.testTag(TOP_BAR_TAG),
    )
}
