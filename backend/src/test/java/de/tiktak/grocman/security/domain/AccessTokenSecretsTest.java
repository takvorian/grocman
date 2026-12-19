package de.tiktak.grocman.security.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** The text of personal access tokens (Q-SEC-3). */
class AccessTokenSecretsTest {

    @Test // Q-SEC-3: prefix plus 256 random bits, URL-safe, never twice the same
    void generate_givesRecognisableRandomTokens() {
        Set<String> tokens = new HashSet<>();
        IntStream.range(0, 1_000).forEach(index -> tokens.add(AccessTokenSecrets.generate()));

        assertThat(tokens).hasSize(1_000).allMatch(token -> token.matches("gms_[A-Za-z0-9_-]{43}"))
                .allMatch(AccessTokenSecrets::isWellFormed);
    }

    @Test
    void isWellFormed_rejectsEverythingElse() {
        String valid = AccessTokenSecrets.generate();

        assertThat(AccessTokenSecrets.isWellFormed(valid.substring(1))).isFalse();
        assertThat(AccessTokenSecrets.isWellFormed(valid + "A")).isFalse();
        assertThat(AccessTokenSecrets.isWellFormed(valid.substring(0, 46) + "=")).isFalse();
        assertThat(AccessTokenSecrets.isWellFormed("GMS_" + valid.substring(4))).isFalse();
        assertThat(AccessTokenSecrets.isWellFormed("")).isFalse();
    }

    @Test // A01.1: pairing codes have their own prefix and are never mistaken for tokens
    void pairingCodes_areRecognisableAndDistinctFromTokens() {
        String code = AccessTokenSecrets.generatePairingCode();

        assertThat(code).matches("gmp_[A-Za-z0-9_-]{43}");
        assertThat(AccessTokenSecrets.isWellFormedPairingCode(code)).isTrue();
        assertThat(AccessTokenSecrets.isWellFormed(code)).isFalse();
        assertThat(AccessTokenSecrets.isWellFormedPairingCode(AccessTokenSecrets.generate())).isFalse();
        assertThat(AccessTokenSecrets.isWellFormedPairingCode(code + "x")).isFalse();
        assertThat(AccessTokenSecrets.generatePairingCode()).isNotEqualTo(code);
    }

    @Test // Q-SEC-3: the stored form is SHA-256 in lower-case hexadecimal (FIPS 180-2 test vector)
    void hash_isSha256InHex() {
        assertThat(AccessTokenSecrets.hash("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
                .hasSize(AccessTokenSecrets.HASH_LENGTH);
    }
}
