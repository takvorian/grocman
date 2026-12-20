@file:OptIn(ExperimentalCoroutinesApi::class)

package de.tiktak.grocman.core.storage

import kotlinx.coroutines.ExperimentalCoroutinesApi
import de.tiktak.grocman.core.network.ServerAddress
import de.tiktak.grocman.core.security.LockDelay
import de.tiktak.grocman.testing.InMemoryDataStore
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** A01.6 / A00.9 / A00.11: the device settings survive in the DataStore. */
class DeviceSettingsRepositoryTest {

    @Test
    fun `A01_6 defaults before anything is chosen`() = runTest(UnconfinedTestDispatcher()) {
        val repository = DeviceSettingsRepository(InMemoryDataStore())
        assertEquals(DeviceSettings(), repository.current())
        assertEquals(LockDelay.FIVE_MINUTES, repository.current().lockDelay)
    }

    @Test
    fun `A01_6 every setting is stored`() = runTest(UnconfinedTestDispatcher()) {
        val repository = DeviceSettingsRepository(InMemoryDataStore())
        val address = ServerAddress.parse("http://grocman.example.org:8080")!!

        repository.setServerAddress(address)
        repository.setLanguage("de")
        repository.setColorScheme(ColorSchemeChoice.DARK)
        repository.setUnlockEnabled(true)
        repository.setLockDelay(LockDelay.IMMEDIATELY)

        assertEquals(DeviceSettings(address, "de", ColorSchemeChoice.DARK, true, LockDelay.IMMEDIATELY), repository.current())
    }
}
