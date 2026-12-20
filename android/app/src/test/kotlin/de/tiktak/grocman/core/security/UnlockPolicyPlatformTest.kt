package de.tiktak.grocman.core.security

import android.security.keystore.KeyProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** H3: the policy's own copies of platform constants that need API 30 match the platform. */
@RunWith(AndroidJUnit4::class)
class UnlockPolicyPlatformTest {

    @Test
    fun `H3 the key authentication types are the platform's`() {
        assertEquals(KeyProperties.AUTH_DEVICE_CREDENTIAL, UnlockPolicy.KEY_AUTH_DEVICE_CREDENTIAL)
        assertEquals(KeyProperties.AUTH_BIOMETRIC_STRONG, UnlockPolicy.KEY_AUTH_BIOMETRIC_STRONG)
    }
}
