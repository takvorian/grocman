package de.tiktak.grocman.core.security

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/** H3 / A00.11 / Q-SEC-11: every decision about the system dialog and the keystore key, per API level. */
class UnlockPolicyTest {

    private val texts = UnlockPromptTexts("Unlock", "Fingerprint", "Password")

    @Test
    fun `H3 availability of a strong biometric`() {
        assertEquals(UnlockAvailability.AVAILABLE, UnlockPolicy.availabilityOf(BiometricManager.BIOMETRIC_SUCCESS))
        assertEquals(UnlockAvailability.NOT_SET_UP, UnlockPolicy.availabilityOf(BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED))
        listOf(
            BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE,
            BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE,
            BiometricManager.BIOMETRIC_ERROR_SECURITY_UPDATE_REQUIRED,
            BiometricManager.BIOMETRIC_ERROR_UNSUPPORTED,
            BiometricManager.BIOMETRIC_STATUS_UNKNOWN,
        ).forEach { assertEquals("$it", UnlockAvailability.UNSUPPORTED, UnlockPolicy.availabilityOf(it)) }
    }

    @Test
    fun `H3 permanent lock-out, nothing enrolled and a hardware error are different outcomes`() {
        assertSame(UnlockOutcome.UsePassword, UnlockPolicy.outcomeOf(BiometricPrompt.ERROR_NEGATIVE_BUTTON))
        assertSame(UnlockOutcome.Cancelled, UnlockPolicy.outcomeOf(BiometricPrompt.ERROR_USER_CANCELED))
        assertSame(UnlockOutcome.Cancelled, UnlockPolicy.outcomeOf(BiometricPrompt.ERROR_CANCELED))
        assertEquals(UnlockOutcome.Failed(UnlockProblem.LOCKED_OUT_TEMPORARILY), UnlockPolicy.outcomeOf(BiometricPrompt.ERROR_LOCKOUT))
        assertEquals(UnlockOutcome.Failed(UnlockProblem.LOCKED_OUT), UnlockPolicy.outcomeOf(BiometricPrompt.ERROR_LOCKOUT_PERMANENT))
        listOf(BiometricPrompt.ERROR_NO_BIOMETRICS, BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL).forEach {
            assertEquals(UnlockOutcome.Failed(UnlockProblem.NOT_ENROLLED), UnlockPolicy.outcomeOf(it))
        }
        listOf(
            BiometricPrompt.ERROR_HW_UNAVAILABLE,
            BiometricPrompt.ERROR_HW_NOT_PRESENT,
            BiometricPrompt.ERROR_VENDOR,
            BiometricPrompt.ERROR_SECURITY_UPDATE_REQUIRED,
        ).forEach { assertEquals(UnlockOutcome.Failed(UnlockProblem.HARDWARE_ERROR), UnlockPolicy.outcomeOf(it)) }
        listOf(BiometricPrompt.ERROR_TIMEOUT, BiometricPrompt.ERROR_UNABLE_TO_PROCESS, BiometricPrompt.ERROR_NO_SPACE).forEach {
            assertEquals(UnlockOutcome.Failed(UnlockProblem.TRY_AGAIN), UnlockPolicy.outcomeOf(it))
        }
    }

    @Test
    fun `H3 Q-SEC-11 the dialog offers the device lock from API 30, before that a negative button`() {
        assertEquals(PromptSpec(BIOMETRIC_STRONG, "Password"), UnlockPolicy.prompt(26, texts))
        assertEquals(PromptSpec(BIOMETRIC_STRONG, "Password"), UnlockPolicy.prompt(29, texts))
        assertEquals(PromptSpec(BIOMETRIC_STRONG or DEVICE_CREDENTIAL, null), UnlockPolicy.prompt(30, texts))
        assertEquals(PromptSpec(BIOMETRIC_STRONG or DEVICE_CREDENTIAL, null), UnlockPolicy.prompt(37, texts))
    }

    @Test
    fun `H3 Q-SEC-11 the key specification per protection and API level`() {
        val device = KeySpec(userAuthenticationRequired = false, invalidatedByBiometricEnrollment = false, authentication = null)
        assertEquals(device, UnlockPolicy.keySpec(KeyProtection.DEVICE, 26))
        assertEquals(device, UnlockPolicy.keySpec(KeyProtection.DEVICE, 37))
        assertEquals(
            KeySpec(userAuthenticationRequired = true, invalidatedByBiometricEnrollment = true, authentication = null),
            UnlockPolicy.keySpec(KeyProtection.USER_AUTHENTICATION, 29),
        )
        assertEquals(
            KeySpec(true, true, AuthenticationParameters(0, UnlockPolicy.KEY_AUTH_BIOMETRIC_STRONG or UnlockPolicy.KEY_AUTH_DEVICE_CREDENTIAL)),
            UnlockPolicy.keySpec(KeyProtection.USER_AUTHENTICATION, 30),
        )
    }
}
