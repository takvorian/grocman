package de.tiktak.grocman.security.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * The text of access tokens (Q-SEC-3): {@value #PREFIX} followed by {@value #RANDOM_BYTES} random bytes from
 * {@link SecureRandom} (256 bits) in URL-safe Base64 without padding, 47 characters in all. The prefix makes a leaked
 * token recognisable (secret scanners, logs). Pairing codes (A01.1) have the same form with the prefix
 * {@value #PAIRING_PREFIX}. Only the SHA-256 hash is stored and looked up: a fast hash is enough for
 * 256 random bits, which cannot be guessed. The lookup by hash is done by the database index; no token or hash is ever
 * compared in Java code.
 */
final class AccessTokenSecrets {

    /** Fixed prefix of every token ("GrocMan secret"). */
    static final String PREFIX = "gms_";
    /** Fixed prefix of every pairing code ("GrocMan pairing"). */
    static final String PAIRING_PREFIX = "gmp_";
    /** Length of the stored hash: SHA-256 in hexadecimal. */
    static final int HASH_LENGTH = 64;
    private static final int RANDOM_BYTES = 32;
    private static final String HASH_ALGORITHM = "SHA-256";
    private static final String RANDOM_PART = "[A-Za-z0-9_-]{" + Base64.getUrlEncoder().withoutPadding()
            .encodeToString(new byte[RANDOM_BYTES]).length() + "}";
    private static final Pattern WELL_FORMED = Pattern.compile(Pattern.quote(PREFIX) + RANDOM_PART);
    private static final Pattern WELL_FORMED_PAIRING_CODE = Pattern.compile(Pattern.quote(PAIRING_PREFIX)
            + RANDOM_PART);
    private static final SecureRandom RANDOM = new SecureRandom();

    private AccessTokenSecrets() {
    }

    /** A new random token. */
    static String generate() {
        return generate(PREFIX);
    }

    /** A new random pairing code. */
    static String generatePairingCode() {
        return generate(PAIRING_PREFIX);
    }

    /** Whether {@code token} has the form of a token; anything else is rejected without a database lookup. */
    static boolean isWellFormed(String token) {
        return WELL_FORMED.matcher(token).matches();
    }

    /** Whether {@code code} has the form of a pairing code; anything else is rejected without a database lookup. */
    static boolean isWellFormedPairingCode(String code) {
        return WELL_FORMED_PAIRING_CODE.matcher(code).matches();
    }

    private static String generate(String prefix) {
        byte[] random = new byte[RANDOM_BYTES];
        RANDOM.nextBytes(random);
        return prefix + Base64.getUrlEncoder().withoutPadding().encodeToString(random);
    }

    /** The stored form: SHA-256 of the UTF-8 text, lower-case hexadecimal. */
    static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance(HASH_ALGORITHM).digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException missing) {
            throw new IllegalStateException("Every Java platform provides " + HASH_ALGORITHM, missing);
        }
    }
}
