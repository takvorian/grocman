package de.tiktak.grocman.common.text;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Names that must be unique (roles, most master data). The display name keeps what the user typed, trimmed; a second
 * column {@code normalized_name} of length {@value #KEY_MAX_LENGTH} holds the {@link #comparisonKey comparison key}
 * and carries the unique constraint. The key is printable ASCII and already folded, so no collation of H2, MariaDB or
 * PostgreSQL can equate two different keys or tell two equal keys apart: uniqueness ignores case and accents
 * identically everywhere. The service checks the key before saving and answers a duplicate with 409
 * {@code NAME_NOT_UNIQUE}, a name whose key is longer than {@value #KEY_MAX_LENGTH} with 400 {@code NAME_TOO_LONG}.
 */
public final class UniqueNames {

    /** Longest comparison key: the length of every column holding one. */
    public static final int KEY_MAX_LENGTH = 255;

    /** Combining diacritical marks of Latin, Greek and Cyrillic letters (U+0300–U+036F), the "accents". */
    private static final Pattern ACCENTS = Pattern.compile("[\\u0300-\\u036F]+");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final char ESCAPE_START = '{';
    private static final char ESCAPE_END = '}';
    private static final int FIRST_PRINTABLE_ASCII = 0x20;
    private static final int LAST_PRINTABLE_ASCII = 0x7E;

    private UniqueNames() {
    }

    /** The name as shown: what the user typed without leading and trailing white space. */
    public static String displayName(String name) {
        return name.strip();
    }

    /**
     * Comparison key: Unicode NFKD, lower case ({@link Locale#ROOT}), {@code ß} as {@code ss}, accents
     * (U+0300–U+036F) removed, trimmed, inner white space collapsed to one space, and then every code point outside
     * printable ASCII, and the braces themselves, written as {@code {hex}} (lower case). "Gäste", " GÄSTE " and
     * "gaste" have the key {@code gaste}; "jørg" has {@code j{f8}rg}, different from {@code jorg}; marks of other
     * scripts stay ("が" is {@code {304b}{3099}}, not "か").
     */
    public static String comparisonKey(String name) {
        String decomposed = Normalizer.normalize(name, Normalizer.Form.NFKD);
        String lowerCase = decomposed.toLowerCase(Locale.ROOT).replace("ß", "ss");
        String withoutAccents = ACCENTS.matcher(lowerCase).replaceAll("");
        return escapeToAscii(WHITESPACE.matcher(withoutAccents.strip()).replaceAll(" "));
    }

    /** Whether the key of {@code name} fits its column. */
    public static boolean keyFits(String name) {
        return comparisonKey(name).length() <= KEY_MAX_LENGTH;
    }

    private static String escapeToAscii(String text) {
        StringBuilder key = new StringBuilder(text.length());
        text.codePoints().forEach(codePoint -> {
            if (isPlainAscii(codePoint)) {
                key.appendCodePoint(codePoint);
            } else {
                key.append(ESCAPE_START).append(Integer.toHexString(codePoint)).append(ESCAPE_END);
            }
        });
        return key.toString();
    }

    private static boolean isPlainAscii(int codePoint) {
        return codePoint >= FIRST_PRINTABLE_ASCII && codePoint <= LAST_PRINTABLE_ASCII && codePoint != ESCAPE_START
                && codePoint != ESCAPE_END;
    }
}
