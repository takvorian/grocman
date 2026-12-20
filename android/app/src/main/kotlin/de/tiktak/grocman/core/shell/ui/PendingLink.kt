package de.tiktak.grocman.core.shell.ui

import android.content.Intent
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The latest link delivered to the running activity (`onNewIntent`, N4). The shell opens it when it is composed, i.e.
 * only while signed in and unlocked; while locked it waits (a newer link replaces it), at sign-out it is dropped.
 */
class PendingLink {
    private val link = MutableStateFlow<Intent?>(null)

    val latest: StateFlow<Intent?> = link.asStateFlow()

    fun offer(intent: Intent) {
        link.value = intent
    }

    /** The link, removed: it is opened once. */
    fun take(): Intent? = link.getAndUpdateNull()

    fun drop() {
        link.value = null
    }

    private fun MutableStateFlow<Intent?>.getAndUpdateNull(): Intent? {
        while (true) {
            val current = value
            if (compareAndSet(current, null)) return current
        }
    }
}

val LocalPendingLink = staticCompositionLocalOf { PendingLink() }
