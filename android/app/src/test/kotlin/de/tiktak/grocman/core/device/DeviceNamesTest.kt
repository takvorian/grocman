package de.tiktak.grocman.core.device

import de.tiktak.grocman.testing.FakeDeviceInfo
import org.junit.Assert.assertEquals
import org.junit.Test

/** Q-SEC-3 / A01.1: the token is named after the device. */
class DeviceNamesTest {

    @Test
    fun `Q-SEC-3 manufacturer and model`() {
        assertEquals("Google Pixel 9", DeviceNames.of(FakeDeviceInfo("google", "Pixel 9")))
    }

    @Test
    fun `Q-SEC-3 the manufacturer is not repeated`() {
        assertEquals("Samsung Galaxy S25", DeviceNames.of(FakeDeviceInfo("samsung", "Samsung Galaxy S25")))
    }

    @Test
    fun `missing parts and the length limit`() {
        assertEquals("Fairphone", DeviceNames.of(FakeDeviceInfo("Fairphone", " ")))
        assertEquals("FP5", DeviceNames.of(FakeDeviceInfo("", "FP5")))
        assertEquals("Android", DeviceNames.of(FakeDeviceInfo("", "")))
        assertEquals(DeviceNames.MAX_LENGTH, DeviceNames.of(FakeDeviceInfo("x", "y".repeat(200))).length)
    }
}
