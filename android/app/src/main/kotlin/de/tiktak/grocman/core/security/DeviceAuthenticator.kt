package de.tiktak.grocman.core.security

import javax.crypto.Cipher

/** Whether the device can unlock the app with a biometric (A00.11). */
enum class UnlockAvailability {
    /** A strong biometric (fingerprint, face) is set up. */
    AVAILABLE,

    /** The hardware exists, but no biometric is enrolled or no device lock is set: the offer is not shown. */
    NOT_SET_UP,

    /** No suitable hardware. */
    UNSUPPORTED,
}

/** The texts of the system dialog; the app provides them in the chosen language. */
data class UnlockPromptTexts(val title: String, val subtitle: String, val negativeButton: String)

/** How the system dialog ended. */
sealed interface UnlockOutcome {
    /** Unlocked: [cipher] is now usable for one operation. */
    class Unlocked(val cipher: Cipher) : UnlockOutcome

    /** The user cancelled (or the system did, e.g. the app went to the background). */
    data object Cancelled : UnlockOutcome

    /** The user chose the negative button: sign in with the password instead. */
    data object UsePassword : UnlockOutcome

    /** The dialog failed; [problem] says why, so that the app can explain it (H3). */
    data class Failed(val problem: UnlockProblem = UnlockProblem.TRY_AGAIN) : UnlockOutcome
}

/** Why unlocking failed. */
enum class UnlockProblem {
    /** Not recognised or another passing error: try again. */
    TRY_AGAIN,

    /** Too many attempts: the sensor is blocked for a short time. */
    LOCKED_OUT_TEMPORARILY,

    /** Too many attempts: the sensor stays blocked until the device is unlocked with its screen lock. */
    LOCKED_OUT,

    /** No biometric (or device lock) is enrolled any more. */
    NOT_ENROLLED,

    /** The sensor is unavailable or broken. */
    HARDWARE_ERROR,
}

/** The system unlock dialog (BiometricPrompt), behind an interface so that everything above it is testable (D7). */
interface DeviceAuthenticator {
    fun availability(): UnlockAvailability

    /** Whether the device lock (PIN, pattern) can also unlock: from Android 11 (API 30) with a crypto key. */
    val allowsDeviceCredential: Boolean

    suspend fun authenticate(cipher: Cipher, texts: UnlockPromptTexts): UnlockOutcome
}
