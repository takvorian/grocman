package de.tiktak.grocman.label.domain;

import de.tiktak.grocman.masterdata.domain.BarcodeCodes;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The texts in the QR codes of labels: {@code grocman:p:<id>} for products (FM-QR-1), {@code grcy:p:<id>} on labels
 * printed by Grocy (FM-QR-7). Read like barcodes: white space and case do not matter.
 */
final class LabelCodes {

    private static final String PRODUCT_PREFIX = "grocman:p:";
    private static final Pattern CODE = Pattern.compile("(grocman|grcy):p:([0-9]+)", Pattern.CASE_INSENSITIVE);
    private static final String GROCY = "grcy";

    /** A product label: its number in this installation or, if {@code grocy}, in the Grocy it was printed with. */
    record ProductCode(boolean grocy, long number) {
    }

    private LabelCodes() {
    }

    static String ofProduct(long productId) {
        return PRODUCT_PREFIX + productId;
    }

    /** The product a label names; empty for every other text, also for labels of other records (FM-QR-8). */
    static Optional<ProductCode> parse(String code) {
        Matcher matcher = CODE.matcher(BarcodeCodes.stored(code));
        if (!matcher.matches()) {
            return Optional.empty();
        }
        OptionalLong number = number(matcher.group(2));
        return number.isEmpty() ? Optional.empty()
                : Optional.of(new ProductCode(GROCY.equalsIgnoreCase(matcher.group(1)), number.getAsLong()));
    }

    private static OptionalLong number(String digits) {
        try {
            return OptionalLong.of(Long.parseLong(digits));
        } catch (NumberFormatException tooLarge) {
            return OptionalLong.empty();
        }
    }
}
