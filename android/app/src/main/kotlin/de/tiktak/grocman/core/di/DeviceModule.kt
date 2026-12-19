package de.tiktak.grocman.core.di

import android.content.Context
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import de.tiktak.grocman.core.device.AndroidDeviceInfo
import de.tiktak.grocman.core.device.AppVisibility
import de.tiktak.grocman.core.device.DeviceInfo
import de.tiktak.grocman.core.device.MonotonicClock
import de.tiktak.grocman.core.device.ProcessLifecycleVisibility
import de.tiktak.grocman.core.device.SystemMonotonicClock
import de.tiktak.grocman.core.security.AndroidKeyStoreGateway
import de.tiktak.grocman.core.security.BiometricPromptAuthenticator
import de.tiktak.grocman.core.security.CurrentActivity
import de.tiktak.grocman.core.security.DeviceAuthenticator
import de.tiktak.grocman.core.security.KeyStoreGateway
import javax.inject.Singleton

/**
 * The device functions (D7): keystore, unlock dialog, clock, process lifecycle, device model. Tests replace this
 * module with fakes (`@TestInstallIn(replaces = [DeviceModule::class])`).
 */
@Module
@InstallIn(SingletonComponent::class)
interface DeviceModule {

    @Binds
    fun clock(clock: SystemMonotonicClock): MonotonicClock

    @Binds
    fun visibility(visibility: ProcessLifecycleVisibility): AppVisibility

    @Binds
    @Singleton
    fun deviceInfo(info: AndroidDeviceInfo): DeviceInfo

    companion object {
        @Provides
        @Singleton
        fun keyStore(device: DeviceInfo): KeyStoreGateway = AndroidKeyStoreGateway(device.apiLevel)

        @Provides
        @Singleton
        fun authenticator(@ApplicationContext context: Context, activity: CurrentActivity, device: DeviceInfo): DeviceAuthenticator =
            BiometricPromptAuthenticator(context, activity, device.apiLevel)
    }
}
