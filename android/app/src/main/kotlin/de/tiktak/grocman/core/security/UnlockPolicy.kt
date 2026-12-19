package de.tiktak.grocman.core.security

/**
 * What the keystore and the system dialog allow on an API level (A00.11, Q-SEC-11).
 *
 * From Android 11 (API 30) a key can require "biometric or device lock" for every use, so the device lock (PIN,
 * pattern) is the fallback in the dialog. Before (API 26–29) a key that must be unlocked for every use, and is
 * invalidated by a new fingerprint, can only be unlocked with a biometric; the fallback there is the sign-in with
 * the password (negative button of the dialog).
 */
object UnlockPolicy {
    const val FIRST_LEVEL_WITH_DEVICE_CREDENTIAL = 30

    fun allowsDeviceCredential(apiLevel: Int): Boolean = apiLevel >= FIRST_LEVEL_WITH_DEVICE_CREDENTIAL
}
