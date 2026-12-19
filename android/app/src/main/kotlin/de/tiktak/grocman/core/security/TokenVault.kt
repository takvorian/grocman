package de.tiktak.grocman.core.security

import java.security.GeneralSecurityException
import java.security.ProviderException
import javax.crypto.Cipher

/** Result of opening the stored token. */
sealed interface OpenResult {
    class Opened(val token: String) : OpenResult

    /** The dialog was dismissed; the app stays locked. */
    data object Cancelled : OpenResult

    /** The user wants to sign in with the password instead. */
    data object UsePassword : OpenResult

    /** The dialog failed for a reason the user must be told (lock-out, nothing enrolled, sensor error; H3). */
    data class Refused(val problem: UnlockProblem) : OpenResult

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

    /** Encrypts [token] with the device key; [SealResult.NotSealed] when the keystore fails (H2). */
    fun sealWithDeviceKey(token: String): SealResult = guarded(SealResult.NotSealed) {
        SealResult.Sealed(TokenSealer.seal(token, KeyProtection.DEVICE, encryptionCipher(KeyProtection.DEVICE)))
    }

    /** Encrypts [token] with the unlock key; the user confirms with the system dialog. */
    suspend fun sealWithUnlockKey(token: String, texts: UnlockPromptTexts): SealResult {
        val cipher = guarded(null) { encryptionCipher(KeyProtection.USER_AUTHENTICATION) }
            ?: return SealResult.NotSealed
        return when (val outcome = authenticator.authenticate(cipher, texts)) {
            is UnlockOutcome.Unlocked -> guarded(SealResult.NotSealed) {
                SealResult.Sealed(TokenSealer.seal(token, KeyProtection.USER_AUTHENTICATION, outcome.cipher))
            }
            else -> SealResult.NotSealed
        }
    }

    /** Decrypts the stored token; with the unlock key only after the system dialog succeeded. */
    suspend fun open(sealed: SealedToken, texts: UnlockPromptTexts): OpenResult {
        val cipher = guarded(null) { keys.decryptionCipher(sealed.protection, sealed.iv) }
            ?: return OpenResult.KeyInvalidated
        if (sealed.protection == KeyProtection.DEVICE) {
            return opened(sealed, cipher)
        }
        return when (val outcome = authenticator.authenticate(cipher, texts)) {
            is UnlockOutcome.Unlocked -> opened(sealed, outcome.cipher)
            UnlockOutcome.UsePassword -> OpenResult.UsePassword
            UnlockOutcome.Cancelled -> OpenResult.Cancelled
            is UnlockOutcome.Failed ->
                if (outcome.problem == UnlockProblem.TRY_AGAIN) OpenResult.Cancelled else OpenResult.Refused(outcome.problem)
        }
    }

    /** Opens a token protected by the device key, which needs no dialog. */
    fun openWithoutDialog(sealed: SealedToken): OpenResult {
        check(sealed.protection == KeyProtection.DEVICE) { "Only the device key opens without the unlock dialog" }
        return guarded(OpenResult.KeyInvalidated) { opened(sealed, keys.decryptionCipher(KeyProtection.DEVICE, sealed.iv)) }
    }

    /** Deletes the key of [protection]; a keystore failure leaves it behind, unusable without the stored token. */
    fun deleteKey(protection: KeyProtection) = guarded(Unit) { keys.deleteKey(protection) }

    fun deleteKeys() = KeyProtection.entries.forEach(::deleteKey)

    /** H3: a key invalidated since it was created (new fingerprint, device lock removed) is replaced by a new one. */
    private fun encryptionCipher(protection: KeyProtection): Cipher = try {
        keys.encryptionCipher(protection)
    } catch (_: KeyInvalidatedException) {
        keys.deleteKey(protection)
        keys.encryptionCipher(protection)
    }

    /**
     * Q-SEC-11 / H2: every keystore failure (loading the key, initialising the cipher, `doFinal`) counts as an unusable
     * key: the caller signs in again or continues without a stored token; the app never crashes or loops on it.
     */
    private inline fun <T> guarded(fallback: T, block: () -> T): T = try {
        block()
    } catch (_: GeneralSecurityException) {
        fallback
    } catch (_: ProviderException) {
        fallback
    } catch (_: KeyInvalidatedException) {
        fallback
    }

    private fun opened(sealed: SealedToken, cipher: Cipher): OpenResult =
        TokenSealer.open(sealed, cipher)?.let { OpenResult.Opened(it) } ?: OpenResult.KeyInvalidated
}
