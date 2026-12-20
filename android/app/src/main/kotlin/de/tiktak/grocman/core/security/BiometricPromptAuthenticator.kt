package de.tiktak.grocman.core.security

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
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
    private val apiLevel: Int,
) : DeviceAuthenticator {

    override val allowsDeviceCredential: Boolean = UnlockPolicy.allowsDeviceCredential(apiLevel)

    override fun availability(): UnlockAvailability =
        UnlockPolicy.availabilityOf(BiometricManager.from(context).canAuthenticate(BIOMETRIC_STRONG))

    override suspend fun authenticate(cipher: Cipher, texts: UnlockPromptTexts): UnlockOutcome {
        val activity = currentActivity.activity ?: return UnlockOutcome.Failed()
        return suspendCancellableCoroutine { continuation ->
            val callback = object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    val unlocked = result.cryptoObject?.cipher
                    continuation.resume(unlocked?.let { UnlockOutcome.Unlocked(it) } ?: UnlockOutcome.Failed())
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    continuation.resume(UnlockPolicy.outcomeOf(errorCode))
                }
            }
            val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback)
            prompt.authenticate(promptInfo(texts), BiometricPrompt.CryptoObject(cipher))
            continuation.invokeOnCancellation { prompt.cancelAuthentication() }
        }
    }

    private fun promptInfo(texts: UnlockPromptTexts): BiometricPrompt.PromptInfo {
        val spec = UnlockPolicy.prompt(apiLevel, texts)
        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(texts.title)
            .setSubtitle(texts.subtitle)
            .setConfirmationRequired(false)
            .setAllowedAuthenticators(spec.authenticators)
        spec.negativeButtonText?.let(builder::setNegativeButtonText)
        return builder.build()
    }
}
