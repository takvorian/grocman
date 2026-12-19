package de.tiktak.grocman.settings.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Q-SEC-9: AES-256-GCM with a key from GROCMAN_SECRET_KEY via HKDF-SHA-256. */
class SecretCipherTest {

    private static final String KEY = "unit-test-key-0123456789abcdefghij";
    private static final String OTHER_KEY = "another-unit-test-key-0123456789abc";
    private static final String SETTING = "mail.password";
    private static final String PLAINTEXT = "S3cret-pässword";

    private final SecretCipher cipher = SecretCipher.forConfiguredKey(KEY, false);

    @Test
    void encrypted_decryptsAndCarriesTheVersionPrefix() {
        String stored = cipher.encrypt(PLAINTEXT, SETTING);

        assertThat(stored).startsWith(SecretCipher.FORMAT_V1).doesNotContain(PLAINTEXT);
        assertThat(cipher.decrypt(stored, SETTING)).contains(PLAINTEXT);
        assertThat(SecretCipher.forConfiguredKey(KEY, false).decrypt(stored, SETTING)).contains(PLAINTEXT);
    }

    @Test
    void equalValues_giveDifferentCiphertexts() {
        assertThat(cipher.encrypt(PLAINTEXT, SETTING)).isNotEqualTo(cipher.encrypt(PLAINTEXT, SETTING));
    }

    @Test
    void anotherKey_cannotDecrypt() {
        String stored = cipher.encrypt(PLAINTEXT, SETTING);

        assertThat(SecretCipher.forConfiguredKey(OTHER_KEY, false).decrypt(stored, SETTING)).isEmpty();
    }

    @Test
    void anotherSetting_cannotDecrypt() {
        assertThat(cipher.decrypt(cipher.encrypt(PLAINTEXT, SETTING), "barcode.apiKey")).isEmpty();
    }

    @Test
    void tamperedCiphertext_cannotDecrypt() {
        String stored = cipher.encrypt(PLAINTEXT, SETTING);
        byte[] bytes = Base64.getDecoder().decode(stored.substring(SecretCipher.FORMAT_V1.length()));
        bytes[bytes.length - 1] ^= 1;

        assertThat(cipher.decrypt(SecretCipher.FORMAT_V1 + Base64.getEncoder().encodeToString(bytes), SETTING))
                .isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "plain", "v2:AAAA", "v1:not base64!", "v1:AAAAAAAAAAAAAAAA", "v1:"})
    void malformedValues_cannotDecrypt(String stored) {
        assertThat(cipher.decrypt(stored, SETTING)).isEmpty();
    }

    @Test
    void emptyPlaintext_roundTrips() {
        assertThat(cipher.decrypt(cipher.encrypt("", SETTING), SETTING)).contains("");
    }

    @Test
    void missingKey_refusesToStart() {
        for (String missing : new String[] {null, "", "   "}) {
            assertThatThrownBy(() -> SecretCipher.forConfiguredKey(missing, false))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("GROCMAN_SECRET_KEY is not set");
        }
    }

    @Test
    void shortKey_refusesToStartWithoutShowingTheKey() {
        String shortKey = "x".repeat(SecretCipher.MIN_KEY_LENGTH - 1);

        assertThatThrownBy(() -> SecretCipher.forConfiguredKey(shortKey, false))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("at least 32 characters")
                .message().doesNotContain(shortKey);
        assertThat(SecretCipher.forConfiguredKey("y".repeat(SecretCipher.MIN_KEY_LENGTH), false)).isNotNull();
    }

    @Test
    void developmentKey_onlyInTheDevelopmentProfile() {
        assertThatThrownBy(() -> SecretCipher.forConfiguredKey(SecretCipher.DEVELOPMENT_KEY, false))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("development key");
        assertThat(SecretCipher.forConfiguredKey(SecretCipher.DEVELOPMENT_KEY, true).decrypt(
                SecretCipher.forConfiguredKey(SecretCipher.DEVELOPMENT_KEY, true).encrypt("a", SETTING), SETTING))
                .contains("a");
    }

    @Test
    void toString_hidesTheKey() {
        assertThat(cipher.toString()).doesNotContain(KEY).contains("hidden");
    }

    @Test
    void longestSecret_fitsTheColumn() {
        String longest = "€".repeat(SettingCodecs.SECRET_MAX_LENGTH);

        assertThat(cipher.encrypt(longest, SETTING).getBytes(StandardCharsets.UTF_8).length)
                .isLessThanOrEqualTo(Setting.VALUE_MAX_LENGTH);
    }
}
