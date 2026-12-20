package de.tiktak.grocman.testing

import dagger.Module
import dagger.Provides
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import de.tiktak.grocman.core.device.AppVisibility
import de.tiktak.grocman.core.device.DeviceInfo
import de.tiktak.grocman.core.device.MonotonicClock
import de.tiktak.grocman.core.di.DeviceModule
import de.tiktak.grocman.core.security.DeviceAuthenticator
import de.tiktak.grocman.core.security.KeyStoreGateway
import javax.inject.Singleton

/** D7: every device function of the app replaced by a fake for the Robolectric UI tests. */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [DeviceModule::class])
object FakeDeviceModule {
    @Provides
    @Singleton
    fun fakeClock() = FakeClock()

    @Provides
    fun clock(fake: FakeClock): MonotonicClock = fake

    @Provides
    @Singleton
    fun fakeVisibility() = FakeAppVisibility()

    @Provides
    fun visibility(fake: FakeAppVisibility): AppVisibility = fake

    @Provides
    @Singleton
    fun deviceInfo(): DeviceInfo = FakeDeviceInfo()

    @Provides
    @Singleton
    fun fakeKeyStore() = FakeKeyStoreGateway()

    @Provides
    fun keyStore(fake: FakeKeyStoreGateway): KeyStoreGateway = fake

    @Provides
    @Singleton
    fun fakeAuthenticator() = FakeDeviceAuthenticator()

    @Provides
    fun authenticator(fake: FakeDeviceAuthenticator): DeviceAuthenticator = fake
}
