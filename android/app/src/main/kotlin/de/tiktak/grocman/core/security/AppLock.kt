package de.tiktak.grocman.core.security

import de.tiktak.grocman.core.device.MonotonicClock
import java.util.concurrent.atomic.AtomicInteger

/**
 * When the app must be unlocked again (A00.11, Q-SEC-11): after it was in the background for at least the lock delay.
 * While a screen holds a [KeepUnlocked] (cooking, shopping list), the app does not re-lock. Plain logic; the session
 * manager feeds it the visibility of the app and acts on [shouldLockOnReturn].
 */
class AppLock(private val clock: MonotonicClock) {

    private val keepUnlockedHolders = AtomicInteger()

    @Volatile
    private var backgroundSince: Long? = null

    /** Whether a screen currently forbids re-locking. */
    val isKeptUnlocked: Boolean get() = keepUnlockedHolders.get() > 0

    fun onBackground() {
        backgroundSince = clock.elapsedMillis()
    }

    /**
     * Called when the app comes back: whether it must be locked now. Locking only applies while unlocking is enabled;
     * a screen keeping the app unlocked wins.
     */
    fun shouldLockOnReturn(unlockEnabled: Boolean, delay: LockDelay): Boolean {
        val since = backgroundSince ?: return false
        backgroundSince = null
        return unlockEnabled && !isKeptUnlocked && clock.elapsedMillis() - since >= delay.millis
    }

    /** Keeps the app unlocked until [KeepUnlocked.release] (A00.11: cooking, shopping list). */
    fun keepUnlocked(): KeepUnlocked {
        keepUnlockedHolders.incrementAndGet()
        return KeepUnlocked { keepUnlockedHolders.decrementAndGet() }
    }

    /** A claim to stay unlocked; release exactly once. */
    class KeepUnlocked internal constructor(private val onRelease: () -> Unit) {
        private var released = false

        fun release() {
            if (!released) {
                released = true
                onRelease()
            }
        }
    }
}
