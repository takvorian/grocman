package de.tiktak.grocman.core.security

import java.security.GeneralSecurityException
import javax.crypto.Cipher

/** Result of opening the stored token. */
sealed interface OpenResult {
    class Opened(val token: String) : OpenResult

    /** The dialog was dismissed; the app stays locked. */
    data object Cancelled : OpenResult

    /** The user wants to sign in with the password instead. */
    data object UsePassword : OpenResult

    /** The key is gone (new fingerprint, device lock removed) or the token unreadable: sign in again (A00.11). */
    data object KeyInvalidated : OpenResult
}

/** Result of protecting the token with the unlock key. */
sealed interface SealResult {
    class Sealed(val token: SealedToken) : SealResult

    data object NotSealed : SealResult
}

/**
 * Keeps the device token encrypted with a keystore key (Q-SEC-11): with the [KeyProtection.DEVICE] key while unlocking
 * is off, with the [KeyProtection.USER_AUTHENTICATION] key once the user enabled it; that key is only usable right
 * after the system unlock dialog.
 */
class TokenVault(private val keys: KeyStoreGateway, private val authenticator: DeviceAuthenticator) {

    fun sealWithDeviceKey(token: String): SealedToken =
        TokenSealer.seal(token, KeyProtection.DEVICE, keys.encryptionCipher(KeyProtection.DEVICE))

    /** Encrypts [token] with the unlock key; the user confirms with the system dialog. */
    suspend fun sealWithUnlockKey(token: String, texts: UnlockPromptTexts): SealResult {
        val cipher = try {
            keys.encryptionCipher(KeyProtection.USER_AUTHENTICATION)
        } catch (_: GeneralSecurityException) {
            return SealResult.NotSealed
        }
        return when (val outcome = authenticator.authenticate(cipher, texts)) {
            is UnlockOutcome.Unlocked ->
                SealResult.Sealed(TokenSealer.seal(token, KeyProtection.USER_AUTHENTICATION, outcome.cipher))
            else -> SealResult.NotSealed
        }
    }

    /** Decrypts the stored token; with the unlock key only after the system dialog succeeded. */
    suspend fun open(sealed: SealedToken, texts: UnlockPromptTexts): OpenResult {
        val cipher = try {
            keys.decryptionCipher(sealed.protection, sealed.iv)
        } catch (_: KeyInvalidatedException) {
            return OpenResult.KeyInvalidated
        }
        if (sealed.protection == KeyProtection.DEVICE) {
            return opened(sealed, cipher)
        }
        return when (val outcome = authenticator.authenticate(cipher, texts)) {
            is UnlockOutcome.Unlocked -> opened(sealed, outcome.cipher)
            UnlockOutcome.UsePassword -> OpenResult.UsePassword
            UnlockOutcome.Cancelled, UnlockOutcome.Failed -> OpenResult.Cancelled
        }
    }

    /** Opens a token protected by the device key, which needs no dialog. */
    fun openWithoutDialog(sealed: SealedToken): OpenResult {
        check(sealed.protection == KeyProtection.DEVICE) { "Only the device key opens without the unlock dialog" }
        return try {
            opened(sealed, keys.decryptionCipher(KeyProtection.DEVICE, sealed.iv))
        } catch (_: KeyInvalidatedException) {
            OpenResult.KeyInvalidated
        }
    }

    fun deleteKey(protection: KeyProtection) = keys.deleteKey(protection)

    fun deleteKeys() = KeyProtection.entries.forEach(keys::deleteKey)

    private fun opened(sealed: SealedToken, cipher: Cipher): OpenResult =
        TokenSealer.open(sealed, cipher)?.let { OpenResult.Opened(it) } ?: OpenResult.KeyInvalidated
}
