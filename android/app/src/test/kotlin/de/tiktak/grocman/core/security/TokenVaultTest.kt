package de.tiktak.grocman.core.security

import de.tiktak.grocman.testing.FakeDeviceAuthenticator
import de.tiktak.grocman.testing.FakeDeviceAuthenticator.Answer
import de.tiktak.grocman.testing.FakeKeyStoreGateway
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Q-SEC-11 / A00.11: the token is stored only encrypted; the unlock key is usable only after the system dialog. */
class TokenVaultTest {

    private val keys = FakeKeyStoreGateway()
    private val authenticator = FakeDeviceAuthenticator()
    private val vault = TokenVault(keys, authenticator)
    private val prompt = UnlockPromptTexts("Unlock", "Fingerprint", "Password")

    @Test
    fun `Q-SEC-11 the device key encrypts and opens without dialog`() = runTest {
        val sealed = (vault.sealWithDeviceKey("gms_secret") as SealResult.Sealed).token

        assertEquals(KeyProtection.DEVICE, sealed.protection)
        assertFalse(String(sealed.ciphertext, Charsets.UTF_8).contains("gms_secret"))
        assertEquals("gms_secret", (vault.openWithoutDialog(sealed) as OpenResult.Opened).token)
        assertEquals("gms_secret", (vault.open(sealed, prompt) as OpenResult.Opened).token)
        assertTrue(authenticator.prompts.isEmpty())
    }

    @Test
    fun `Q-SEC-11 the unlock key needs the dialog to seal and to open`() = runTest {
        val sealed = (vault.sealWithUnlockKey("gms_secret", prompt) as SealResult.Sealed).token

        assertEquals(KeyProtection.USER_AUTHENTICATION, sealed.protection)
        assertEquals("gms_secret", (vault.open(sealed, prompt) as OpenResult.Opened).token)
        assertEquals(listOf(prompt, prompt), authenticator.prompts)
    }

    @Test
    fun `A00_11 a dismissed dialog keeps the token closed`() = runTest {
        val sealed = (vault.sealWithUnlockKey("gms_secret", prompt) as SealResult.Sealed).token

        authenticator.nextOutcome = Answer.CANCEL
        assertSame(OpenResult.Cancelled, vault.open(sealed, prompt))
        authenticator.nextOutcome = Answer.FAIL
        assertSame(OpenResult.Cancelled, vault.open(sealed, prompt))
        authenticator.nextOutcome = Answer.USE_PASSWORD
        assertSame(OpenResult.UsePassword, vault.open(sealed, prompt))
    }

    @Test
    fun `A00_11 sealing fails when the dialog is dismissed or no key can be created`() = runTest {
        authenticator.nextOutcome = Answer.CANCEL
        assertSame(SealResult.NotSealed, vault.sealWithUnlockKey("gms_secret", prompt))
        keys.failCreatingUnlockKey = true
        assertSame(SealResult.NotSealed, vault.sealWithUnlockKey("gms_secret", prompt))
    }

    @Test
    fun `A00_11 an invalidated key means sign in again`() = runTest {
        val sealed = (vault.sealWithUnlockKey("gms_secret", prompt) as SealResult.Sealed).token
        keys.invalidate(KeyProtection.USER_AUTHENTICATION)

        assertSame(OpenResult.KeyInvalidated, vault.open(sealed, prompt))
    }

    @Test
    fun `Q-SEC-11 a deleted key or a manipulated ciphertext opens nothing`() = runTest {
        val sealed = (vault.sealWithDeviceKey("gms_secret") as SealResult.Sealed).token
        val manipulated = SealedToken(sealed.protection, sealed.iv, sealed.ciphertext.copyOf().also { it[0] = (it[0] + 1).toByte() })
        assertSame(OpenResult.KeyInvalidated, vault.openWithoutDialog(manipulated))

        vault.deleteKeys()
        assertFalse(keys.hasKey(KeyProtection.DEVICE))
        assertSame(OpenResult.KeyInvalidated, vault.openWithoutDialog(sealed))
    }

    @Test(expected = IllegalStateException::class)
    fun `the unlock key never opens without dialog`() = runTest {
        val sealed = (vault.sealWithUnlockKey("gms_secret", prompt) as SealResult.Sealed).token
        vault.openWithoutDialog(sealed)
    }

    @Test
    fun `each sealing uses a fresh IV`() {
        val first = (vault.sealWithDeviceKey("gms_secret") as SealResult.Sealed).token
        val second = (vault.sealWithDeviceKey("gms_secret") as SealResult.Sealed).token
        assertNotEquals(first.iv.toList(), second.iv.toList())
        vault.deleteKey(KeyProtection.DEVICE)
        assertFalse(keys.hasKey(KeyProtection.DEVICE))
    }

    @Test
    fun `Q-SEC-11 the device lock is the fallback from API 30`() {
        assertFalse(UnlockPolicy.allowsDeviceCredential(26))
        assertFalse(UnlockPolicy.allowsDeviceCredential(29))
        assertTrue(UnlockPolicy.allowsDeviceCredential(30))
        assertTrue(UnlockPolicy.allowsDeviceCredential(37))
    }

    private val keystoreFailures = listOf(java.security.KeyStoreException("broken"), java.security.ProviderException("broken"))

    @Test
    fun `H2 Q-SEC-11 a keystore failure while opening means the key is invalidated, never a crash`() = runTest {
        val device = (vault.sealWithDeviceKey("gms_secret") as SealResult.Sealed).token
        val unlock = (vault.sealWithUnlockKey("gms_secret", prompt) as SealResult.Sealed).token
        for (failure in keystoreFailures) {
            keys.failure = failure
            assertSame(OpenResult.KeyInvalidated, vault.openWithoutDialog(device))
            assertSame(OpenResult.KeyInvalidated, vault.open(unlock, prompt))
            keys.failure = null
            keys.doFinalFailure = failure
            assertSame(OpenResult.KeyInvalidated, vault.openWithoutDialog(device))
            assertSame(OpenResult.KeyInvalidated, vault.open(unlock, prompt))
            keys.doFinalFailure = null
        }
    }

    @Test
    fun `H2 Q-SEC-11 a keystore failure while sealing means not sealed`() = runTest {
        for (failure in keystoreFailures) {
            keys.failure = failure
            assertSame(SealResult.NotSealed, vault.sealWithDeviceKey("gms_secret"))
            assertSame(SealResult.NotSealed, vault.sealWithUnlockKey("gms_secret", prompt))
            keys.failure = null
            keys.doFinalFailure = failure
            assertSame(SealResult.NotSealed, vault.sealWithDeviceKey("gms_secret"))
            assertSame(SealResult.NotSealed, vault.sealWithUnlockKey("gms_secret", prompt))
            keys.doFinalFailure = null
        }
    }

    @Test
    fun `H2 deleting keys survives a keystore failure`() {
        keys.failure = java.security.ProviderException("broken")
        vault.deleteKeys()
    }

    @Test
    fun `H3 an invalidated key is replaced when sealing, the old token cannot be opened`() = runTest {
        val old = (vault.sealWithUnlockKey("gms_old", prompt) as SealResult.Sealed).token
        keys.invalidate(KeyProtection.USER_AUTHENTICATION)

        val fresh = (vault.sealWithUnlockKey("gms_new", prompt) as SealResult.Sealed).token

        assertEquals("gms_new", (vault.open(fresh, prompt) as OpenResult.Opened).token)
        assertSame(OpenResult.KeyInvalidated, vault.open(old, prompt))
    }

    @Test
    fun `H3 a failed dialog with a reason is refused with that reason, a passing failure counts as cancelled`() = runTest {
        val sealed = (vault.sealWithUnlockKey("gms_secret", prompt) as SealResult.Sealed).token
        authenticator.nextOutcome = Answer.LOCKED_OUT
        assertEquals(OpenResult.Refused(UnlockProblem.LOCKED_OUT), vault.open(sealed, prompt))
        authenticator.nextOutcome = Answer.HARDWARE_ERROR
        assertEquals(OpenResult.Refused(UnlockProblem.HARDWARE_ERROR), vault.open(sealed, prompt))
    }
}
