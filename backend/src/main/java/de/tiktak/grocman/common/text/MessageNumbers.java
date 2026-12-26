package de.tiktak.grocman.common.text;

import java.math.BigDecimal;
import java.text.DecimalFormatSymbols;
import java.util.Locale;

/**
 * Numbers in messages (Q-I18N-3): whoever passes an argument passes the number itself; here it gets the decimal
 * separator of the message's language. No grouping and no other change: the decimal places are those of the number,
 * whole numbers and everything that is no decimal number stay as they are.
 */
public final class MessageNumbers {

    private static final char POINT = '.';

    private MessageNumbers() {
    }

    /** {@code argument} as it is written in {@code language}: a text for a decimal number, else unchanged. */
    public static Object localize(Object argument, Locale language) {
        if (!(argument instanceof BigDecimal number)) {
            return argument;
        }
        char separator = DecimalFormatSymbols.getInstance(language).getDecimalSeparator();
        return number.toPlainString().replace(POINT, separator);
    }
}
