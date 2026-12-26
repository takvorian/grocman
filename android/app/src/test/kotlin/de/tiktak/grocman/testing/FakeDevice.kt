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
import de.tiktak.grocman.core.security.UnlockProblem
import de.tiktak.grocman.core.security.UnlockPromptTexts
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.update

/** A clock the test moves forward (A00.11 lock times). */
class FakeClock(start: Long = 1_000_000L) : MonotonicClock {
    private val time = MutableStateFlow(start)

    var now: Long
        get() = time.value
        set(value) {
            time.value = value
        }

    override fun elapsedMillis(): Long = now

    private val sleeping = MutableStateFlow(0)

    /** For every sleeper the time it last found too early; a sleeper whose time has come stays unsettled until it left. */
    private val foundTooEarly = ConcurrentHashMap<Any, Long>()

    /** Wakes when the test has moved the clock far enough. */
    override suspend fun sleep(millis: Long) {
        val until = now + millis
        val sleeper = Any()
        foundTooEarly[sleeper] = NOT_YET
        sleeping.update { it + 1 }
        try {
            time.first { current -> (current >= until).also { due -> if (!due) foundTooEarly[sleeper] = current } }
        } finally {
            foundTooEarly.remove(sleeper)
            sleeping.update { it - 1 }
        }
    }

    /** Waits until exactly [count] coroutines sleep on this clock: a timer has been started, or stopped. */
    suspend fun awaitSleepers(count: Int) = eventually { sleeping.first { it == count } }

    /** Waits until every sleeper has seen the current time: those still asleep are asleep because it is too early. */
    suspend fun awaitSettled() = awaitCondition { foundTooEarly.values.all { it == now } }

    fun advanceMinutes(minutes: Long) {
        now += minutes * 60_000L
    }

    private companion object {
        const val NOT_YET = Long.MIN_VALUE
    }
}

/** App visibility the test switches. */
class FakeAppVisibility : AppVisibility {
    private val events = MutableSharedFlow<Visibility>(extraBufferCapacity = 16, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    private val sent = AtomicInteger()
    private val handled = AtomicInteger()

    override fun changes(): Flow<Visibility> = events.transform { change ->
        emit(change)
        handled.incrementAndGet()
    }

    fun background() = send(Visibility.BACKGROUND)

    fun foreground() = send(Visibility.FOREGROUND)

    /** Waits until the session manager has decided about every change sent so far. */
    suspend fun awaitHandled() = awaitCondition { handled.get() == sent.get() }

    private fun send(change: Visibility) {
        sent.incrementAndGet()
        events.tryEmit(change)
    }
}

class FakeDeviceInfo(
    override val manufacturer: String = "Example",
    override val model: String = "Phone 1",
    override val apiLevel: Int = 34,
) : DeviceInfo

/**
 * Software AES keys instead of the Android Keystore. Unlike the platform, the cipher of a
 * [KeyProtection.USER_AUTHENTICATION] key works without the dialog: tests prove that the dialog is asked for through
 * [FakeDeviceAuthenticator.prompts]. [invalidate] simulates a new fingerprint (the key then refuses, like the
 * platform's), [failure] and [doFinalFailure] a broken keystore (H2).
 */
class FakeKeyStoreGateway : KeyStoreGateway {
    private val keys = mutableMapOf<KeyProtection, SecretKey>()
    private val invalidated = mutableSetOf<KeyProtection>()
    var failCreatingUnlockKey = false

    /** H2: thrown by every keystore call (loading or creating the key, initialising the cipher, deleting). */
    var failure: Throwable? = null

    /** H2: thrown by `doFinal` of the ciphers handed out (sealing and unsealing). */
    var doFinalFailure: Throwable? = null

    fun hasKey(protection: KeyProtection) = protection in keys

    fun invalidate(protection: KeyProtection) {
        invalidated += protection
    }

    override fun encryptionCipher(protection: KeyProtection): Cipher {
        failure?.let { throw it }
        if (protection == KeyProtection.USER_AUTHENTICATION && failCreatingUnlockKey) {
            throw java.security.InvalidAlgorithmParameterException("no biometric enrolled")
        }
        if (protection in invalidated) {
            // Like the platform: the old key refuses; TokenVault deletes it and creates a new one (H3).
            throw KeyInvalidatedException()
        }
        val key = keys.getOrPut(protection) { KeyGenerator.getInstance("AES").apply { init(256) }.generateKey() }
        return cipher().apply { init(Cipher.ENCRYPT_MODE, key) }
    }

    override fun decryptionCipher(protection: KeyProtection, iv: ByteArray): Cipher {
        failure?.let { throw it }
        val key = keys[protection] ?: throw KeyInvalidatedException()
        if (protection in invalidated) {
            throw KeyInvalidatedException()
        }
        return cipher().apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv)) }
    }

    override fun deleteKey(protection: KeyProtection) {
        failure?.let { throw it }
        keys.remove(protection)
        invalidated -= protection
    }

    private fun cipher(): Cipher = doFinalFailure?.let(::FailingCipher) ?: Cipher.getInstance(TRANSFORMATION)

    /** A working AES-GCM cipher whose `doFinal` throws [failure], as a broken keystore does. */
    private class FailingCipher(failure: Throwable) : Cipher(FailingSpi(failure), FailingProvider, TRANSFORMATION)

    private object FailingProvider : java.security.Provider("GrocmanFailingKeystore", 1.0, "Test keystore that fails")

    private class FailingSpi(private val failure: Throwable) : javax.crypto.CipherSpi() {
        private val iv = ByteArray(12)
        override fun engineSetMode(mode: String?) = Unit
        override fun engineSetPadding(padding: String?) = Unit
        override fun engineGetBlockSize() = 16
        override fun engineGetOutputSize(inputLen: Int) = inputLen + 16
        override fun engineGetIV(): ByteArray = iv
        override fun engineGetParameters(): java.security.AlgorithmParameters? = null
        override fun engineInit(opmode: Int, key: java.security.Key?, random: java.security.SecureRandom?) = Unit
        override fun engineInit(opmode: Int, key: java.security.Key?, params: java.security.spec.AlgorithmParameterSpec?, random: java.security.SecureRandom?) = Unit
        override fun engineInit(opmode: Int, key: java.security.Key?, params: java.security.AlgorithmParameters?, random: java.security.SecureRandom?) = Unit
        override fun engineUpdate(input: ByteArray?, offset: Int, len: Int): ByteArray = throw failure
        override fun engineUpdate(input: ByteArray?, offset: Int, len: Int, output: ByteArray?, outputOffset: Int): Int = throw failure
        override fun engineDoFinal(input: ByteArray?, offset: Int, len: Int): ByteArray = throw failure
        override fun engineDoFinal(input: ByteArray?, offset: Int, len: Int, output: ByteArray?, outputOffset: Int): Int = throw failure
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
    enum class Answer { UNLOCK, CANCEL, USE_PASSWORD, FAIL, LOCKED_OUT_TEMPORARILY, LOCKED_OUT, NOT_ENROLLED, HARDWARE_ERROR }

    var nextOutcome: Answer = Answer.UNLOCK
    val prompts = mutableListOf<UnlockPromptTexts>()

    /** Runs while the dialog is shown, e.g. the app going to the background for the PIN screen (N3). */
    var whileShown: suspend () -> Unit = {}

    override fun availability(): UnlockAvailability = availability

    override suspend fun authenticate(cipher: Cipher, texts: UnlockPromptTexts): UnlockOutcome {
        prompts += texts
        whileShown()
        return when (nextOutcome) {
            Answer.UNLOCK -> UnlockOutcome.Unlocked(cipher)
            Answer.CANCEL -> UnlockOutcome.Cancelled
            Answer.USE_PASSWORD -> UnlockOutcome.UsePassword
            Answer.FAIL -> UnlockOutcome.Failed()
            Answer.LOCKED_OUT_TEMPORARILY -> UnlockOutcome.Failed(UnlockProblem.LOCKED_OUT_TEMPORARILY)
            Answer.LOCKED_OUT -> UnlockOutcome.Failed(UnlockProblem.LOCKED_OUT)
            Answer.NOT_ENROLLED -> UnlockOutcome.Failed(UnlockProblem.NOT_ENROLLED)
            Answer.HARDWARE_ERROR -> UnlockOutcome.Failed(UnlockProblem.HARDWARE_ERROR)
        }
    }
}
