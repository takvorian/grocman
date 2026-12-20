package de.tiktak.grocman.core.device

import android.os.Build
import javax.inject.Inject

/** What the app needs to know about the device. */
interface DeviceInfo {
    /** Manufacturer as reported by the system, e.g. `Google`. */
    val manufacturer: String

    /** Model as reported by the system, e.g. `Pixel 9`. */
    val model: String

    /** API level of the system, e.g. 26 for Android 8.0. */
    val apiLevel: Int
}

@DeviceAdapter
class AndroidDeviceInfo @Inject constructor() : DeviceInfo {
    override val manufacturer: String = Build.MANUFACTURER.orEmpty()
    override val model: String = Build.MODEL.orEmpty()
    override val apiLevel: Int = Build.VERSION.SDK_INT
}
