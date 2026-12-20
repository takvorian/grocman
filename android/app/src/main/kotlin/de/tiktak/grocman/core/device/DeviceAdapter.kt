package de.tiktak.grocman.core.device

/**
 * Marks a thin adapter to a device function (keystore, biometric prompt, clock, process lifecycle, device model).
 * Everything that uses such a function depends on its interface and is tested with fakes (D7); the adapter itself only
 * forwards to the platform, is not counted in the coverage (Q-QA-2) and is checked on a real device. Keep it free of
 * decisions: they belong into plain, tested Kotlin.
 */
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.CLASS)
annotation class DeviceAdapter
