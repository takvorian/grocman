package de.tiktak.grocman.testing

import de.tiktak.grocman.core.device.AppVisibility
import de.tiktak.grocman.core.device.DeviceInfo
import de.tiktak.grocman.core.device.MonotonicClock
import de.tiktak.grocman.core.device.Visibility
import de.tiktak.grocman.core.security.DeviceAuthenticator
import de.tiktak.grocman.core.security.KeyInvalidatedException
import de.tiktak.grocman.core.security.KeyProtection
import de.tiktak.grocman.core.security.KeyStoreGateway
import de.tiktak.grocman.core.security.UnlockAvailability
import de.tiktak.grocman.core.security.UnlockOutcome
import de.tiktak.grocman.core.security.UnlockPromptTexts
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow

/** A clock the test moves forward (A00.11 lock times). */
class FakeClock(var now: Long = 1_000_000L) : MonotonicClock {
    override fun elapsedMillis(): Long = now

    fun advanceMinutes(minutes: Long) {
        now += minutes * 60_000L
    }
}

/** App visibility the test switches. */
class FakeAppVisibility : AppVisibility {
    private val events = MutableSharedFlow<Visibility>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    override fun changes(): Flow<Visibility> = events

    fun background() {
        events.tryEmit(Visibility.BACKGROUND)
    }

    fun foreground() {
        events.tryEmit(Visibility.FOREGROUND)
    }
}

class FakeDeviceInfo(
    override val manufacturer: String = "Example",
    override val model: String = "Phone 1",
    override val apiLevel: Int = 34,
) : DeviceInfo

/**
 * Software AES keys instead of the Android Keystore. A key of [KeyProtection.USER_AUTHENTICATION] is "locked" like the
 * real one: its cipher only works after [FakeDeviceAuthenticator] unlocked it. [invalidate] simulates a new fingerprint.
 */
class FakeKeyStoreGateway : KeyStoreGateway {
    private val keys = mutableMapOf<KeyProtection, SecretKey>()
    private val invalidated = mutableSetOf<KeyProtection>()
    var failCreatingUnlockKey = false

    fun hasKey(protection: KeyProtection) = protection in keys

    fun invalidate(protection: KeyProtection) {
        invalidated += protection
    }

    override fun encryptionCipher(protection: KeyProtection): Cipher {
        if (protection == KeyProtection.USER_AUTHENTICATION && failCreatingUnlockKey) {
            throw java.security.InvalidAlgorithmParameterException("no biometric enrolled")
        }
        if (protection in invalidated) {
            keys.remove(protection)
            invalidated -= protection
        }
        val key = keys.getOrPut(protection) { KeyGenerator.getInstance("AES").apply { init(256) }.generateKey() }
        return Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key) }
    }

    override fun decryptionCipher(protection: KeyProtection, iv: ByteArray): Cipher {
        val key = keys[protection] ?: throw KeyInvalidatedException()
        if (protection in invalidated) {
            throw KeyInvalidatedException()
        }
        return Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv)) }
    }

    override fun deleteKey(protection: KeyProtection) {
        keys.remove(protection)
        invalidated -= protection
    }

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

/** The system unlock dialog: answers with [nextOutcome]; records the texts it was shown with. */
class FakeDeviceAuthenticator(
    var availability: UnlockAvailability = UnlockAvailability.AVAILABLE,
    override val allowsDeviceCredential: Boolean = true,
) : DeviceAuthenticator {
    enum class Answer { UNLOCK, CANCEL, USE_PASSWORD, FAIL }

    var nextOutcome: Answer = Answer.UNLOCK
    val prompts = mutableListOf<UnlockPromptTexts>()

    override fun availability(): UnlockAvailability = availability

    override suspend fun authenticate(cipher: Cipher, texts: UnlockPromptTexts): UnlockOutcome {
        prompts += texts
        return when (nextOutcome) {
            Answer.UNLOCK -> UnlockOutcome.Unlocked(cipher)
            Answer.CANCEL -> UnlockOutcome.Cancelled
            Answer.USE_PASSWORD -> UnlockOutcome.UsePassword
            Answer.FAIL -> UnlockOutcome.Failed
        }
    }
}
