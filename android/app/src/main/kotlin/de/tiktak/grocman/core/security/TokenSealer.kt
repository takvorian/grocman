package de.tiktak.grocman.core.security

import java.security.GeneralSecurityException
import java.security.ProviderException
import javax.crypto.Cipher

/** Encrypts and decrypts the device token with a cipher from the [KeyStoreGateway]. */
object TokenSealer {

    fun seal(token: String, protection: KeyProtection, cipher: Cipher): SealedToken =
        SealedToken(protection, cipher.iv, cipher.doFinal(token.toByteArray(Charsets.UTF_8)))

    /** The token, or `null` when the ciphertext does not match the key (a defect or a manipulated store). */
    fun open(sealed: SealedToken, cipher: Cipher): String? = try {
        String(cipher.doFinal(sealed.ciphertext), Charsets.UTF_8)
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: ProviderException) {
        null
    }
}
