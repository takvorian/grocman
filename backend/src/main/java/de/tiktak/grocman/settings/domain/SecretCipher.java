package de.tiktak.grocman.settings.domain;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Optional;
import javax.crypto.Cipher;
import javax.crypto.KDF;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.HKDFParameterSpec;

/**
 * Encryption of secret settings (Q-SEC-9), JDK only:
 * <ul>
 *   <li>key: HKDF-SHA-256 over the UTF-8 bytes of {@code GROCMAN_SECRET_KEY} with a fixed salt and context label,
 *       256 bits for AES;</li>
 *   <li>cipher: AES-256-GCM with a random 96-bit nonce per value and a 128-bit tag; the setting key is the associated
 *       data, so a value copied to another setting does not decrypt;</li>
 *   <li>stored form: {@value #FORMAT_V1} followed by Base64 of nonce and ciphertext. The prefix names the scheme, so a
 *       later one can be added next to it.</li>
 * </ul>
 * {@code GROCMAN_SECRET_KEY} must have at least {@value #MIN_KEY_LENGTH} characters; HKDF does not slow down guessing,
 * so it should be random (e.g. {@code openssl rand -base64 32}). The development key of the profile {@code dev} is
 * refused everywhere else. A value that does not decrypt (other key, changed ciphertext) is reported as absent.
 * Neither key nor plaintext ever appear in {@code toString}, logs or exception messages.
 */
public final class SecretCipher {

    /** Fewest characters of {@code GROCMAN_SECRET_KEY}. */
    public static final int MIN_KEY_LENGTH = 32;
    /** The key {@code application-dev.yaml} ships; accepted only in the profile {@code dev}. */
    public static final String DEVELOPMENT_KEY = "dev-profile-only-secret-key-NOT-FOR-PRODUCTION-0000";
    static final String FORMAT_V1 = "v1:";
    private static final String VARIABLE = "GROCMAN_SECRET_KEY";
    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int KEY_BYTES = 32;
    private static final int NONCE_BYTES = 12;
    private static final int TAG_BITS = 128;
    private static final byte[] SALT = "de.tiktak.grocman".getBytes(StandardCharsets.UTF_8);
    private static final byte[] CONTEXT = "grocman settings secret v1".getBytes(StandardCharsets.UTF_8);

    private final SecretKey key;
    private final SecureRandom random = new SecureRandom();

    private SecretCipher(SecretKey key) {
        this.key = key;
    }

    /**
     * The cipher for the configured key.
     *
     * @throws IllegalStateException when the key is missing, shorter than {@value #MIN_KEY_LENGTH} characters, or the
     *     development key outside the profile {@code dev}; the message never contains the key
     */
    public static SecretCipher forConfiguredKey(String configuredKey, boolean developmentProfile) {
        if (configuredKey == null || configuredKey.isBlank()) {
            throw new IllegalStateException(VARIABLE + " is not set: it is the key for encrypted settings (Q-SEC-9). "
                    + "Set it to a random value of at least " + MIN_KEY_LENGTH + " characters, e.g. the output of "
                    + "'openssl rand -base64 32', and keep it with the backups.");
        }
        if (configuredKey.length() < MIN_KEY_LENGTH) {
            throw new IllegalStateException(VARIABLE + " is too short: it needs at least " + MIN_KEY_LENGTH
                    + " characters.");
        }
        if (!developmentProfile && DEVELOPMENT_KEY.equals(configuredKey)) {
            throw new IllegalStateException(VARIABLE + " is the public development key, which only the profile dev "
                    + "accepts. Set a random key of your own.");
        }
        return new SecretCipher(derive(configuredKey));
    }

    private static SecretKey derive(String configuredKey) {
        try {
            KDF hkdf = KDF.getInstance("HKDF-SHA256");
            return hkdf.deriveKey("AES", HKDFParameterSpec.ofExtract()
                    .addIKM(configuredKey.getBytes(StandardCharsets.UTF_8)).addSalt(SALT)
                    .thenExpand(CONTEXT, KEY_BYTES));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HKDF-SHA256 is not available in this JDK", e);
        }
    }

    /** Encrypts {@code plaintext} for the setting {@code settingKey}; a new nonce each time. */
    public String encrypt(String plaintext, String settingKey) {
        byte[] nonce = new byte[NONCE_BYTES];
        random.nextBytes(nonce);
        try {
            Cipher cipher = cipher(Cipher.ENCRYPT_MODE, nonce, settingKey);
            byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] stored = ByteBuffer.allocate(NONCE_BYTES + encrypted.length).put(nonce).put(encrypted).array();
            return FORMAT_V1 + Base64.getEncoder().encodeToString(stored);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("AES-GCM encryption failed", e);
        }
    }

    /** The plaintext, or empty when {@code stored} cannot be decrypted with this key for this setting. */
    public Optional<String> decrypt(String stored, String settingKey) {
        if (!stored.startsWith(FORMAT_V1)) {
            return Optional.empty();
        }
        try {
            byte[] bytes = Base64.getDecoder().decode(stored.substring(FORMAT_V1.length()));
            if (bytes.length <= NONCE_BYTES) {
                return Optional.empty();
            }
            Cipher cipher = cipher(Cipher.DECRYPT_MODE, java.util.Arrays.copyOf(bytes, NONCE_BYTES), settingKey);
            byte[] plain = cipher.doFinal(bytes, NONCE_BYTES, bytes.length - NONCE_BYTES);
            return Optional.of(new String(plain, StandardCharsets.UTF_8));
        } catch (IllegalArgumentException | GeneralSecurityException notDecryptable) {
            return Optional.empty();
        }
    }

    private Cipher cipher(int mode, byte[] nonce, String settingKey) throws GeneralSecurityException {
        Cipher cipher = Cipher.getInstance(TRANSFORMATION);
        cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, nonce));
        cipher.updateAAD(settingKey.getBytes(StandardCharsets.UTF_8));
        return cipher;
    }

    @Override
    public String toString() {
        return "SecretCipher[AES-256-GCM, key hidden]";
    }
}
