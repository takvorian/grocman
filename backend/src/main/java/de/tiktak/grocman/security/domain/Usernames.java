package de.tiktak.grocman.security.domain;

import de.tiktak.grocman.common.text.UniqueNames;
import java.text.Normalizer;
import java.util.regex.Pattern;

/**
 * User names: Unicode letters and digits plus {@code . _ - @}, stored trimmed in Unicode NFC with
 * {@value #MIN_LENGTH} to {@value #MAX_LENGTH} UTF-16 characters (column {@code username} {@code VARCHAR(50)}: H2
 * counts UTF-16 characters, MariaDB and PostgreSQL code points, so the limit fits all three). They are compared by
 * the comparison key of {@link UniqueNames#comparisonKey}, stored in {@code normalized_username}; a name is valid only
 * if that key consists of at least {@value #MIN_LENGTH} characters {@code a-z 0-9 . _ - @}, so "Jörg", "René" and
 * "Strauß" are allowed (keys "jorg", "rene", "strauss") but letters that do not reduce to ASCII (ø, ł, Cyrillic, CJK)
 * and invisible characters are not.
 */
public final class Usernames {

    /** Shortest user name, and shortest key. */
    public static final int MIN_LENGTH = 3;
    /** Longest user name in UTF-16 characters of the NFC form (column {@code username}). */
    public static final int MAX_LENGTH = 50;

    private static final Pattern ALLOWED_CHARACTERS = Pattern.compile("[\\p{L}\\p{M}\\p{N}._@-]+");
    private static final Pattern KEY = Pattern.compile("[a-z0-9._@-]{" + MIN_LENGTH + ",}");

    private Usernames() {
    }

    /** Whether {@code username} follows the rules. */
    public static boolean isValid(String username) {
        String display = displayForm(username);
        return display.length() >= MIN_LENGTH && display.length() <= MAX_LENGTH
                && ALLOWED_CHARACTERS.matcher(display).matches() && isValidKey(normalize(display));
    }

    /**
     * Whether {@code key} can be the key of a valid user name. A sign-in name whose key is not valid cannot belong to a
     * user and is answered without a database query.
     */
    public static boolean isValidKey(String key) {
        return key.length() <= UniqueNames.KEY_MAX_LENGTH && KEY.matcher(key).matches();
    }

    /** The user name as stored and shown: trimmed, in Unicode NFC. */
    public static String displayForm(String username) {
        return Normalizer.normalize(username.strip(), Normalizer.Form.NFC);
    }

    /** The comparison key used for sign-in, lock-out and uniqueness ({@link UniqueNames#comparisonKey}). */
    public static String normalize(String username) {
        return UniqueNames.comparisonKey(username);
    }
}
