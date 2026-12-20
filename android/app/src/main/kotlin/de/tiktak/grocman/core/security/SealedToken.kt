package de.tiktak.grocman.core.security

/** Which keystore key protects the token (A00.11, Q-SEC-11). */
enum class KeyProtection {
    /** Bound to this device only: used without unlocking, when unlocking with biometrics is off. */
    DEVICE,

    /** Usable only right after the user unlocked with a biometric or the device lock. */
    USER_AUTHENTICATION,
}

/** The device token encrypted with AES-GCM under a keystore key; only this form is ever stored. */
class SealedToken(val protection: KeyProtection, val iv: ByteArray, val ciphertext: ByteArray)
