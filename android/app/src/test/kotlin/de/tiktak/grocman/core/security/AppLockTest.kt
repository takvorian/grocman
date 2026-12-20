package de.tiktak.grocman.core.security

import de.tiktak.grocman.testing.FakeClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import kotlinx.coroutines.test.runTest
import org.junit.Test

/** A00.11 / Q-SEC-11: the re-lock after the background time, and the hook that keeps a screen unlocked. */
class AppLockTest {

    private val clock = FakeClock()
    private val lock = AppLock(clock)

    @Test
    fun `A00_11 locks after the delay in the background`() {
        lock.onBackground(tokenInMemory = true)
        clock.advanceMinutes(5)
        assertTrue(lock.shouldLockOnReturn(unlockEnabled = true, delay = LockDelay.FIVE_MINUTES))
    }

    @Test
    fun `A00_11 does not lock before the delay`() {
        lock.onBackground(tokenInMemory = true)
        clock.now += LockDelay.FIVE_MINUTES.millis - 1
        assertFalse(lock.shouldLockOnReturn(unlockEnabled = true, delay = LockDelay.FIVE_MINUTES))
    }

    @Test
    fun `N3 a background phase that starts while the unlock dialog runs does not count`() = runTest {
        lock.whilePrompting { lock.onBackground(tokenInMemory = false) }
        assertFalse(lock.shouldLockOnReturn(unlockEnabled = true, delay = LockDelay.IMMEDIATELY))
        lock.onBackground(tokenInMemory = true)
        assertTrue(lock.shouldLockOnReturn(unlockEnabled = true, delay = LockDelay.IMMEDIATELY))
    }

    @Test
    fun `N3 a dialog shown while unlocked does not suspend the lock`() = runTest {
        lock.whilePrompting { lock.onBackground(tokenInMemory = true) }
        assertTrue(lock.shouldLockOnReturn(unlockEnabled = true, delay = LockDelay.IMMEDIATELY))
    }

    @Test
    fun `A00_11 immediately locks on every return`() {
        lock.onBackground(tokenInMemory = true)
        assertTrue(lock.shouldLockOnReturn(unlockEnabled = true, delay = LockDelay.IMMEDIATELY))
    }

    @Test
    fun `A00_11 never locks while unlocking is off or without background time`() {
        assertFalse(lock.shouldLockOnReturn(unlockEnabled = true, delay = LockDelay.IMMEDIATELY))
        lock.onBackground(tokenInMemory = true)
        clock.advanceMinutes(60)
        assertFalse(lock.shouldLockOnReturn(unlockEnabled = false, delay = LockDelay.ONE_MINUTE))
    }

    @Test
    fun `A00_11 a return is counted once`() {
        lock.onBackground(tokenInMemory = true)
        clock.advanceMinutes(15)
        assertTrue(lock.shouldLockOnReturn(unlockEnabled = true, delay = LockDelay.FIFTEEN_MINUTES))
        assertFalse(lock.shouldLockOnReturn(unlockEnabled = true, delay = LockDelay.FIFTEEN_MINUTES))
    }

    @Test
    fun `A00_11 a screen keeping the app unlocked prevents the re-lock until released`() {
        val first = lock.keepUnlocked()
        val second = lock.keepUnlocked()
        lock.onBackground(tokenInMemory = true)
        clock.advanceMinutes(30)
        assertFalse(lock.shouldLockOnReturn(unlockEnabled = true, delay = LockDelay.ONE_MINUTE))

        first.release()
        first.release()
        assertTrue(lock.isKeptUnlocked)
        second.release()
        assertFalse(lock.isKeptUnlocked)
        lock.onBackground(tokenInMemory = true)
        clock.advanceMinutes(1)
        assertTrue(lock.shouldLockOnReturn(unlockEnabled = true, delay = LockDelay.ONE_MINUTE))
    }

    @Test
    fun `A00_11 lock delays are immediately, 1, 5, 15 minutes with default 5`() {
        assertEquals(listOf(0L, 1L, 5L, 15L), LockDelay.entries.map { it.minutes })
        assertEquals(LockDelay.FIVE_MINUTES, LockDelay.DEFAULT)
        assertEquals(60_000L, LockDelay.ONE_MINUTE.millis)
    }
}
