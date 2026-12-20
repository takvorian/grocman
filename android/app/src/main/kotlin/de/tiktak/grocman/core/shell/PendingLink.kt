package de.tiktak.grocman.core.shell

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The latest link for the shell (N4): the one the app was started with and every one delivered to the running
 * activity. The shell opens it when it is composed, i.e. only while signed in and unlocked; while locked it waits (a
 * newer link replaces it), while signed out it is dropped. [L] is the link type (`Intent` in the app).
 */
class PendingLink<L : Any> {
    private val link = MutableStateFlow<L?>(null)

    val latest: StateFlow<L?> = link.asStateFlow()

    fun offer(value: L) {
        link.value = value
    }

    /** The link, removed: it is opened once. */
    fun take(): L? {
        while (true) {
            val current = link.value
            if (link.compareAndSet(current, null)) return current
        }
    }

    fun drop() {
        link.value = null
    }
}
