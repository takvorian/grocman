package de.tiktak.grocman.core.device

import android.os.SystemClock
import javax.inject.Inject

/** Elapsed time that changes of the wall clock do not affect: for timeouts such as the re-lock (A00.11). */
fun interface MonotonicClock {
    fun elapsedMillis(): Long
}

/** Milliseconds since boot, including deep sleep. */
@DeviceAdapter
class SystemMonotonicClock @Inject constructor() : MonotonicClock {
    override fun elapsedMillis(): Long = SystemClock.elapsedRealtime()
}
