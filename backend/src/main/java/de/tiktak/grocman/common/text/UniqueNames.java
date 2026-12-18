package de.tiktak.grocman.common.text;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Names that must be unique (roles, most master data). The display name keeps what the user typed, trimmed; a second
 * column {@code normalized_name} holds the {@link #comparisonKey comparison key} and carries the unique constraint.
 * Uniqueness then ignores case and accents identically on H2, MariaDB and PostgreSQL, whatever their collation. The
 * service checks the key before saving and answers a duplicate with 409 {@code NAME_NOT_UNIQUE}.
 */
public final class UniqueNames {

    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private UniqueNames() {
    }

    /** The name as shown: what the user typed without leading and trailing white space. */
    public static String displayName(String name) {
        return name.strip();
    }

    /**
     * Comparison key: Unicode NFKD, combining marks removed, lower case ({@link Locale#ROOT}), {@code ß} as
     * {@code ss}, trimmed, inner white space collapsed to one space. "Gäste", " GÄSTE " and "gaste" have the same key.
     */
    public static String comparisonKey(String name) {
        String decomposed = Normalizer.normalize(name, Normalizer.Form.NFKD);
        String withoutMarks = COMBINING_MARKS.matcher(decomposed).replaceAll("");
        String lowerCase = withoutMarks.toLowerCase(Locale.ROOT).replace("ß", "ss");
        return WHITESPACE.matcher(lowerCase.strip()).replaceAll(" ");
    }
}
