package de.tiktak.grocman.core.security

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import de.tiktak.grocman.core.device.DeviceAdapter
import javax.crypto.Cipher
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** The system unlock dialog: a strong biometric, from API 30 also the device lock ([UnlockPolicy]). */
@DeviceAdapter
class BiometricPromptAuthenticator(
    private val context: Context,
    private val currentActivity: CurrentActivity,
    apiLevel: Int,
) : DeviceAuthenticator {

    override val allowsDeviceCredential: Boolean = UnlockPolicy.allowsDeviceCredential(apiLevel)

    override fun availability(): UnlockAvailability =
        when (BiometricManager.from(context).canAuthenticate(BIOMETRIC_STRONG)) {
            BiometricManager.BIOMETRIC_SUCCESS -> UnlockAvailability.AVAILABLE
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> UnlockAvailability.NOT_SET_UP
            else -> UnlockAvailability.UNSUPPORTED
        }

    override suspend fun authenticate(cipher: Cipher, texts: UnlockPromptTexts): UnlockOutcome {
        val activity = currentActivity.activity ?: return UnlockOutcome.Failed
        return suspendCancellableCoroutine { continuation ->
            val callback = object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    val unlocked = result.cryptoObject?.cipher
                    continuation.resume(if (unlocked != null) UnlockOutcome.Unlocked(unlocked) else UnlockOutcome.Failed)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    continuation.resume(outcomeOf(errorCode))
                }
            }
            val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback)
            prompt.authenticate(promptInfo(texts), BiometricPrompt.CryptoObject(cipher))
            continuation.invokeOnCancellation { prompt.cancelAuthentication() }
        }
    }

    private fun promptInfo(texts: UnlockPromptTexts): BiometricPrompt.PromptInfo {
        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(texts.title)
            .setSubtitle(texts.subtitle)
            .setConfirmationRequired(false)
        if (allowsDeviceCredential) {
            builder.setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
        } else {
            builder.setAllowedAuthenticators(BIOMETRIC_STRONG).setNegativeButtonText(texts.negativeButton)
        }
        return builder.build()
    }

    private fun outcomeOf(errorCode: Int): UnlockOutcome = when (errorCode) {
        BiometricPrompt.ERROR_NEGATIVE_BUTTON -> UnlockOutcome.UsePassword
        BiometricPrompt.ERROR_USER_CANCELED, BiometricPrompt.ERROR_CANCELED -> UnlockOutcome.Cancelled
        else -> UnlockOutcome.Failed
    }
}
