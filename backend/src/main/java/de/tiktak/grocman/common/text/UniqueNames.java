package de.tiktak.grocman.common.text;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import java.text.Normalizer;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Names that must be unique (roles, most master data) and, through {@link #requireValidName}, every free-text name.
 *
 * <p>The display name keeps what the user typed without surrounding white space; a second column
 * {@code normalized_name} of length {@value #KEY_MAX_LENGTH} holds the {@link #comparisonKey comparison key} and
 * carries the unique constraint. The key is printable ASCII and already folded, so no collation of H2, MariaDB or
 * PostgreSQL can equate two different keys or tell two equal keys apart: uniqueness ignores case and accents
 * identically everywhere. The service validates the name with {@link #requireValidName}, checks the key before saving
 * and answers a duplicate with 409 {@code NAME_NOT_UNIQUE}.
 *
 * <p>White space means every Unicode space separator (Zs: space, no-break space, thin space, ideographic space, …)
 * and the ASCII controls tab, line feed, vertical tab, form feed and carriage return; display name and key trim it
 * alike, and the key collapses inner runs to one space.
 */
public final class UniqueNames {

    /** Longest comparison key: the length of every column holding one. */
    public static final int KEY_MAX_LENGTH = 255;

    private static final Pattern WHITESPACE = Pattern.compile("[\\p{Zs}\\t\\n\\x0B\\f\\r]+");
    /** Combining diacritical marks (U+0300–U+036F): removed where they sit on a letter. */
    private static final int FIRST_ACCENT = 0x0300;
    private static final int LAST_ACCENT = 0x036F;
    private static final String SHARP_S = "\u00DF";
    private static final String FINAL_SIGMA = "\u03C2";
    private static final String SIGMA = "\u03C3";
    private static final char VERTICAL_TAB = 0x0B;
    private static final char ESCAPE_START = '{';
    private static final char ESCAPE_END = '}';
    private static final int FIRST_PRINTABLE_ASCII = 0x20;
    private static final int LAST_PRINTABLE_ASCII = 0x7E;

    private UniqueNames() {
    }

    /**
     * Validates a free-text name: present after trimming ({@code REQUIRED}), no control (except white space), format
     * (zero-width, bidirectional, soft hyphen), private-use or unassigned character, no unpaired surrogate and no line
     * or paragraph separator ({@code NAME_INVALID_CHARACTER}), at most {@code maxLength} UTF-16 characters after
     * trimming and a key of at most {@value #KEY_MAX_LENGTH} characters ({@code NAME_TOO_LONG}).
     *
     * @throws ValidationException 400 with one field error for {@code field}
     */
    public static void requireValidName(String field, String name, int maxLength) {
        violation(displayName(name), maxLength, true).ifPresent(code -> {
            throw new ValidationException(new FieldViolation(field, code));
        });
    }

    /**
     * Validates a free-text name that is shown but never compared (file names, labels): the same character rules as
     * {@link #requireValidName}, but only the length of the name counts, not that of a comparison key (60 Cyrillic
     * letters have a key of 300 characters).
     *
     * @throws ValidationException 400 with one field error for {@code field}
     */
    public static void requireValidFreeName(String field, String name, int maxLength) {
        violation(displayName(name), maxLength, false).ifPresent(code -> {
            throw new ValidationException(new FieldViolation(field, code));
        });
    }

    /**
     * Whether every character of {@code text} is allowed in a name, for single-line texts that are no names: no control
     * characters but white space, no format, private-use and unassigned characters, no unpaired surrogates, no line and
     * paragraph separators.
     */
    public static boolean hasOnlyAllowedCharacters(String text) {
        return text.codePoints().allMatch(UniqueNames::isAllowed);
    }

    private static Optional<String> violation(String display, int maxLength, boolean withKey) {
        if (display.isEmpty()) {
            return Optional.of(ErrorCodes.FIELD_REQUIRED);
        }
        if (!hasOnlyAllowedCharacters(display)) {
            return Optional.of(ErrorCodes.FIELD_NAME_INVALID_CHARACTER);
        }
        // The length goes first: only a short name is normalised for its key.
        if (display.length() > maxLength || withKey && !keyFits(display)) {
            return Optional.of(ErrorCodes.FIELD_NAME_TOO_LONG);
        }
        return Optional.empty();
    }

    /** The name as shown: what the user typed without leading and trailing white space. In linear time. */
    public static String displayName(String name) {
        int start = 0;
        int end = name.length();
        while (start < end && isWhitespace(name.charAt(start))) {
            start++;
        }
        while (start < end && isWhitespace(name.charAt(end - 1))) {
            end--;
        }
        return name.substring(start, end);
    }

    /** Whether {@code text} has nothing but white space, i.e. an empty {@link #displayName}. */
    public static boolean isBlank(String text) {
        return text.codePoints().allMatch(UniqueNames::isWhitespace);
    }

    /**
     * Comparison key, in this order: Unicode NFKD (compatibility forms are folded on purpose: {@code ſ} is {@code s},
     * full-width letters, Roman-numeral characters and ligatures are their plain letters); lower case
     * ({@link Locale#ROOT}), {@code ß} as {@code ss}, final sigma {@code ς} as {@code σ}; combining marks
     * U+0300–U+036F removed when they follow a letter (directly or after other marks), kept elsewhere, so
     * {@code ≠} stays different from {@code =}; white space trimmed and collapsed to one space; every code point
     * outside printable ASCII, and the braces themselves, written as {@code {hex}} (lower case). "Gäste", " GÄSTE "
     * and "gaste" have the key {@code gaste}; "jørg" has {@code j{f8}rg}. Keys of code points that a later Unicode
     * version assigns or decomposes may differ between JDK versions: accepted.
     */
    public static String comparisonKey(String name) {
        String decomposed = Normalizer.normalize(name, Normalizer.Form.NFKD);
        String folded = decomposed.toLowerCase(Locale.ROOT).replace(SHARP_S, "ss").replace(FINAL_SIGMA, SIGMA);
        String withoutAccents = removeAccentsOnLetters(folded);
        String collapsed = WHITESPACE.matcher(displayName(withoutAccents)).replaceAll(" ");
        return escapeToAscii(collapsed);
    }

    /** Whether the key of {@code name} fits its column. */
    public static boolean keyFits(String name) {
        return comparisonKey(name).length() <= KEY_MAX_LENGTH;
    }

    private static boolean isAllowed(int codePoint) {
        return switch (Character.getType(codePoint)) {
            case Character.CONTROL -> isWhitespace(codePoint);
            case Character.FORMAT, Character.SURROGATE, Character.PRIVATE_USE, Character.UNASSIGNED,
                    Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR -> false;
            default -> true;
        };
    }

    /** The characters of {@link #WHITESPACE}; every one of them is a single {@code char}. */
    private static boolean isWhitespace(int codePoint) {
        return switch (codePoint) {
            case '\t', '\n', VERTICAL_TAB, '\f', '\r' -> true;
            default -> Character.getType(codePoint) == Character.SPACE_SEPARATOR;
        };
    }

    private static String removeAccentsOnLetters(String text) {
        StringBuilder result = new StringBuilder(text.length());
        boolean onLetter = false;
        for (int codePoint : text.codePoints().toArray()) {
            boolean accent = codePoint >= FIRST_ACCENT && codePoint <= LAST_ACCENT;
            if (!(accent && onLetter)) {
                result.appendCodePoint(codePoint);
            }
            if (!isCombiningMark(codePoint)) {
                onLetter = Character.isLetter(codePoint);
            }
        }
        return result.toString();
    }

    private static boolean isCombiningMark(int codePoint) {
        int type = Character.getType(codePoint);
        return type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
                || type == Character.ENCLOSING_MARK;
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
