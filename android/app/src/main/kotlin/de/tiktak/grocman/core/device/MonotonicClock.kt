package de.tiktak.grocman.core.device

import android.os.SystemClock
import kotlinx.coroutines.delay
import javax.inject.Inject

/** Elapsed time that changes of the wall clock do not affect: for timeouts such as the re-lock (A00.11). */
fun interface MonotonicClock {
    fun elapsedMillis(): Long

    /** Suspends for about [millis]; a timer that may stop in deep sleep, so callers check [elapsedMillis] again. */
    suspend fun sleep(millis: Long) = delay(millis)
}

/** Milliseconds since boot, including deep sleep. */
@DeviceAdapter
class SystemMonotonicClock @Inject constructor() : MonotonicClock {
    override fun elapsedMillis(): Long = SystemClock.elapsedRealtime()
}
