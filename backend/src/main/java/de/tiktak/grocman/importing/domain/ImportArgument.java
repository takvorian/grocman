package de.tiktak.grocman.importing.domain;

import java.math.BigDecimal;

/**
 * An argument of a message or question, resolved when it is shown: the log is read in the language of the reader.
 *
 * @param text a plain text, a number as {@link BigDecimal#toPlainString()} writes it, or a text key
 */
public record ImportArgument(Kind kind, String text) {

    /** How {@link ImportArgument#text} is shown. */
    public enum Kind { TEXT, NUMBER, KEY }

    private static final String ENUM_PREFIX = "common.enum.";

    public static ImportArgument text(String text) {
        return new ImportArgument(Kind.TEXT, LogText.shortened(text));
    }

    public static ImportArgument number(BigDecimal number) {
        BigDecimal plain = number.signum() == 0 ? BigDecimal.ZERO : number.stripTrailingZeros();
        return new ImportArgument(Kind.NUMBER, LogText.shortened(plain.toPlainString()));
    }

    public static ImportArgument number(long number) {
        return number(BigDecimal.valueOf(number));
    }

    public static ImportArgument key(String key) {
        return new ImportArgument(Kind.KEY, key);
    }

    /** The label of an enum value. */
    public static ImportArgument label(Enum<?> value) {
        return key(ENUM_PREFIX + value.getDeclaringClass().getSimpleName() + "." + value.name());
    }
}
