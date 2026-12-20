package de.tiktak.grocman.core.shell

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** An action a screen puts into the shell's top bar (A00.4 scanner, the notification bell of A01, …). */
data class TopBarAction(val label: String, @param:DrawableRes val icon: Int, val onClick: () -> Unit)

/** What the top bar shows for one screen (H8). */
data class TopBarContent(val title: String, val onBack: (() -> Unit)?, val actions: List<TopBarAction>)

/**
 * What the shell's top bar shows: the content of the screen that declared it last. A screen that leaves clears it
 * only if it is still the owner, so a screen that is shown meanwhile keeps its bar (H8).
 */
@Stable
class TopBarState {
    private var owner: Any? = null

    var content: TopBarContent? by mutableStateOf(null)
        private set

    fun show(owner: Any, content: TopBarContent) {
        this.owner = owner
        this.content = content
    }

    fun clear(owner: Any) {
        if (this.owner === owner) {
            this.owner = null
            content = null
        }
    }
}
