package de.tiktak.grocman.core.security

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt

/**
 * Every decision about the keystore key and the system dialog (A00.11, Q-SEC-11, H3); the device adapters only apply
 * what this object decides.
 *
 * From Android 11 (API 30) a key can require "biometric or device lock" for every use, so the device lock (PIN,
 * pattern) is the fallback in the dialog. Before (API 26–29) a key that must be unlocked for every use, and is
 * invalidated by a new fingerprint, can only be unlocked with a biometric; the fallback there is the sign-in with
 * the password (negative button of the dialog).
 */
object UnlockPolicy {
    const val FIRST_LEVEL_WITH_DEVICE_CREDENTIAL = 30

    /** `KeyProperties.AUTH_DEVICE_CREDENTIAL` and `AUTH_BIOMETRIC_STRONG` (API 30); checked against the platform. */
    const val KEY_AUTH_DEVICE_CREDENTIAL = 1
    const val KEY_AUTH_BIOMETRIC_STRONG = 2

    /** The key must be authenticated for every single use. */
    const val EVERY_USE = 0

    fun allowsDeviceCredential(apiLevel: Int): Boolean = apiLevel >= FIRST_LEVEL_WITH_DEVICE_CREDENTIAL

    /** `BiometricManager.canAuthenticate(BIOMETRIC_STRONG)` as the app needs it. */
    fun availabilityOf(canAuthenticate: Int): UnlockAvailability = when (canAuthenticate) {
        BiometricManager.BIOMETRIC_SUCCESS -> UnlockAvailability.AVAILABLE
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> UnlockAvailability.NOT_SET_UP
        else -> UnlockAvailability.UNSUPPORTED
    }

    /** How the dialog ended with an error: the user's choice, or a problem that needs its own explanation. */
    fun outcomeOf(errorCode: Int): UnlockOutcome = when (errorCode) {
        BiometricPrompt.ERROR_NEGATIVE_BUTTON -> UnlockOutcome.UsePassword
        BiometricPrompt.ERROR_USER_CANCELED, BiometricPrompt.ERROR_CANCELED -> UnlockOutcome.Cancelled
        BiometricPrompt.ERROR_LOCKOUT -> UnlockOutcome.Failed(UnlockProblem.LOCKED_OUT_TEMPORARILY)
        BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> UnlockOutcome.Failed(UnlockProblem.LOCKED_OUT)
        BiometricPrompt.ERROR_NO_BIOMETRICS, BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL ->
            UnlockOutcome.Failed(UnlockProblem.NOT_ENROLLED)
        BiometricPrompt.ERROR_HW_UNAVAILABLE, BiometricPrompt.ERROR_HW_NOT_PRESENT, BiometricPrompt.ERROR_VENDOR,
        BiometricPrompt.ERROR_SECURITY_UPDATE_REQUIRED -> UnlockOutcome.Failed(UnlockProblem.HARDWARE_ERROR)
        else -> UnlockOutcome.Failed(UnlockProblem.TRY_AGAIN)
    }

    /** What the dialog accepts on [apiLevel], and its negative button (only where the device lock is no option). */
    fun prompt(apiLevel: Int, texts: UnlockPromptTexts): PromptSpec = if (allowsDeviceCredential(apiLevel)) {
        PromptSpec(BIOMETRIC_STRONG or DEVICE_CREDENTIAL, negativeButtonText = null)
    } else {
        PromptSpec(BIOMETRIC_STRONG, negativeButtonText = texts.negativeButton)
    }

    /** The keystore key of [protection] on [apiLevel]. */
    fun keySpec(protection: KeyProtection, apiLevel: Int): KeySpec = when (protection) {
        KeyProtection.DEVICE -> KeySpec(userAuthenticationRequired = false, invalidatedByBiometricEnrollment = false, authentication = null)
        KeyProtection.USER_AUTHENTICATION -> KeySpec(
            userAuthenticationRequired = true,
            invalidatedByBiometricEnrollment = true,
            authentication = AuthenticationParameters(EVERY_USE, KEY_AUTH_BIOMETRIC_STRONG or KEY_AUTH_DEVICE_CREDENTIAL)
                .takeIf { allowsDeviceCredential(apiLevel) },
        )
    }
}

/** The dialog's allowed authenticators (`BiometricManager.Authenticators`) and its negative button, if any. */
data class PromptSpec(val authenticators: Int, val negativeButtonText: String?)

/** How the key is created; [authentication] is `setUserAuthenticationParameters` (API 30 and later only). */
data class KeySpec(
    val userAuthenticationRequired: Boolean,
    val invalidatedByBiometricEnrollment: Boolean,
    val authentication: AuthenticationParameters?,
)

data class AuthenticationParameters(val timeoutSeconds: Int, val types: Int)
