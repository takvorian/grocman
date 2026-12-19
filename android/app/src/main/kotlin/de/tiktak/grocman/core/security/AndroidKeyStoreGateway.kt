package de.tiktak.grocman.core.security

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import de.tiktak.grocman.core.device.DeviceAdapter
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * AES-256-GCM keys in the Android Keystore (Q-SEC-11). The [KeyProtection.USER_AUTHENTICATION] key needs the user's
 * authentication for every use and is invalidated by a newly enrolled biometric and by removing the device lock
 * (A00.11). [UnlockPolicy] decides the key specification per API level; [TokenVault] replaces an invalidated key.
 */
@DeviceAdapter
class AndroidKeyStoreGateway(private val apiLevel: Int) : KeyStoreGateway {

    // Loaded on first use, so that a keystore failure reaches TokenVault instead of failing the injection (H2).
    private val keyStore: KeyStore by lazy { KeyStore.getInstance(PROVIDER).apply { load(null) } }

    override fun encryptionCipher(protection: KeyProtection): Cipher {
        val key = existingKey(protection) ?: createKey(protection)
        return try {
            newCipher().apply { init(Cipher.ENCRYPT_MODE, key) }
        } catch (invalidated: KeyPermanentlyInvalidatedException) {
            throw KeyInvalidatedException(invalidated)
        }
    }

    override fun decryptionCipher(protection: KeyProtection, iv: ByteArray): Cipher {
        val key = existingKey(protection) ?: throw KeyInvalidatedException()
        return try {
            newCipher().apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv)) }
        } catch (invalidated: KeyPermanentlyInvalidatedException) {
            throw KeyInvalidatedException(invalidated)
        }
    }

    override fun deleteKey(protection: KeyProtection) {
        if (keyStore.containsAlias(alias(protection))) {
            keyStore.deleteEntry(alias(protection))
        }
    }

    private fun existingKey(protection: KeyProtection): SecretKey? =
        (keyStore.getEntry(alias(protection), null) as? KeyStore.SecretKeyEntry)?.secretKey

    private fun createKey(protection: KeyProtection): SecretKey {
        val keySpec = UnlockPolicy.keySpec(protection, apiLevel)
        val spec = KeyGenParameterSpec.Builder(alias(protection), KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(KEY_BITS)
            .setUserAuthenticationRequired(keySpec.userAuthenticationRequired)
            .setInvalidatedByBiometricEnrollment(keySpec.invalidatedByBiometricEnrollment)
        // The guard is for Lint only: UnlockPolicy sets the parameters from API 30 alone.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            keySpec.authentication?.let { spec.setUserAuthenticationParameters(it.timeoutSeconds, it.types) }
        }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER).apply { init(spec.build()) }.generateKey()
    }

    private fun newCipher(): Cipher = Cipher.getInstance(TRANSFORMATION)

    private fun alias(protection: KeyProtection) = ALIAS_PREFIX + protection.name.lowercase()

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val ALIAS_PREFIX = "grocman.token."
        const val KEY_BITS = 256
        const val TAG_BITS = 128
    }
}
