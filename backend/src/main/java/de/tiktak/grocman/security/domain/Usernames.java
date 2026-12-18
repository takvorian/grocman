package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.common.text.UniqueNames;
import java.text.Normalizer;
import java.util.regex.Pattern;

/**
 * User names: Unicode letters and digits plus {@code . _ - @}, {@value #MIN_LENGTH} to {@value #MAX_LENGTH}
 * characters (code points of the trimmed input in composed form), stored as entered (trimmed). They are compared by
 * the comparison key of {@link UniqueNames#comparisonKey}, stored in {@code normalized_username}; a name is valid only
 * if that key is plain ASCII ({@code a-z 0-9 . _ - @}), so "Jörg", "René" and "Strauß" are allowed (keys "jorg",
 * "rene", "strauss") but letters that do not reduce to ASCII (ø, Cyrillic, Greek, CJK) are not. The stored key is
 * therefore ASCII, and comparison and uniqueness are the same on every database.
 */
public final class Usernames {

    /** Shortest user name. */
    public static final int MIN_LENGTH = 3;
    /** Longest user name (column {@code username}). */
    public static final int MAX_LENGTH = 50;
    /** Longest comparison key (column {@code normalized_username}): ß and ligatures expand. */
    public static final int KEY_MAX_LENGTH = 100;

    private static final Pattern ALLOWED_CHARACTERS = Pattern.compile("[\\p{L}\\p{M}\\p{N}._@-]+");
    private static final Pattern ASCII_KEY = Pattern.compile("[a-z0-9._@-]+");

    private Usernames() {
    }

    /** Whether {@code username} (trimmed) follows the rules. */
    public static boolean isValid(String username) {
        String trimmed = Normalizer.normalize(username.strip(), Normalizer.Form.NFC);
        int length = trimmed.codePointCount(0, trimmed.length());
        String key = normalize(trimmed);
        return length >= MIN_LENGTH && length <= MAX_LENGTH && ALLOWED_CHARACTERS.matcher(trimmed).matches()
                && key.length() <= KEY_MAX_LENGTH && ASCII_KEY.matcher(key).matches();
    }

    /** The user name as stored and shown: what was entered, trimmed. */
    public static String displayForm(String username) {
        return username.strip();
    }

    /** The comparison key used for sign-in, lock-out and uniqueness ({@link UniqueNames#comparisonKey}). */
    public static String normalize(String username) {
        return UniqueNames.comparisonKey(username);
    }
}
