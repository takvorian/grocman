package de.tiktak.grocman.common.validation;

import java.util.Locale;

/**
 * Colours of records shown as coloured badges or backgrounds: keys (FM-K-1), states (FM-ST), stores without logo
 * (FM-L-2). One format everywhere: {@code #} and six hexadecimal digits, no names, no short form, no alpha; stored in
 * upper case. Requests validate it with {@code @Pattern(regexp = Colors.PATTERN)} (field code {@code PATTERN}).
 */
public final class Colors {

    /** {@code #RRGGBB}, any case. */
    public static final String PATTERN = "^#[0-9A-Fa-f]{6}$";
    /** Length of a stored colour (column type {@code VARCHAR(7)}). */
    public static final int LENGTH = 7;

    private Colors() {
    }

    /** The stored form of a valid colour: upper case. */
    public static String normalize(String color) {
        return color.toUpperCase(Locale.ROOT);
    }
}
