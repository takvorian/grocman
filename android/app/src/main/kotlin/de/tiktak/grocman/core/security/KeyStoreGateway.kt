package de.tiktak.grocman.core.security

import javax.crypto.Cipher

/** The keystore key is gone for good: a fingerprint was added or the device lock removed (A00.11). */
class KeyInvalidatedException(cause: Throwable? = null) : Exception(cause)

/**
 * The keys that protect the device token (Q-SEC-11). Hands out ciphers (AES-GCM) ready for one operation; a cipher of a
 * [KeyProtection.USER_AUTHENTICATION] key works only after the user unlocked with it (BiometricPrompt).
 */
interface KeyStoreGateway {
    /** A cipher that encrypts with the key of [protection]; creates the key if needed. */
    fun encryptionCipher(protection: KeyProtection): Cipher

    /** A cipher that decrypts with the existing key of [protection]. */
    @Throws(KeyInvalidatedException::class)
    fun decryptionCipher(protection: KeyProtection, iv: ByteArray): Cipher

    fun deleteKey(protection: KeyProtection)
}
