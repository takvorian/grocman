package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the content of a package from the text on it (FM-BC-2): {@code 500 g}, {@code 6 x 0,33 l}, {@code 1.000 ml},
 * {@code 250g / 8.8 oz}. The first amount with a known measure counts; several packages are multiplied.
 *
 * <p>Comma and full stop both separate decimals, except one followed by exactly three digits in a small measure (g, ml,
 * mg), where nobody writes thousandths: {@code 1.000 g} is a kilogram, {@code 1.500 kg} is one and a half.
 */
final class ContentText {

    /**
     * An amount in a shipped unit.
     *
     * @param amount already multiplied
     */
    record Content(BigDecimal amount, ShippedUnit unit) {

        boolean isVolume() {
            return unit == ShippedUnit.MILLILITRE || unit == ShippedUnit.LITRE;
        }
    }

    private static final int LONGEST_TEXT = 200;
    private static final int SCALE = 4;
    /** A ton in grams; more is no package. */
    private static final BigDecimal LARGEST = BigDecimal.valueOf(1_000_000);
    private static final String NUMBER = "\\d{1,3}(?:[ \\u00a0]\\d{3})+(?!\\d)|\\d{1,7}(?:[.,]\\d{1,4})?";
    private static final Pattern AMOUNT = Pattern.compile("(?<![\\d.,])(?<packs>(?:\\d{1,3}\\s?[x×*]\\s?){0,3})"
            + "(?<number>" + NUMBER + ")\\s?(?<measure>\\p{L}{1,12})(?!\\p{L})");
    private static final Pattern PACK = Pattern.compile("\\d+");
    private static final Pattern THOUSANDS = Pattern.compile("[1-9]\\d{0,2}[.,]\\d{3}");
    private static final Map<String, Measure> MEASURES = measures();

    /** A notation: how many of the shipped unit it stands for, and whether three decimals are thousands. */
    private record Measure(ShippedUnit unit, BigDecimal factor, boolean small) {
    }

    private ContentText() {
    }

    private static Map<String, Measure> measures() {
        Map<String, Measure> measures = new HashMap<>();
        add(measures, ShippedUnit.GRAM, "1", true, "g", "gr", "gramm", "gram", "grams", "gramme", "grammes");
        add(measures, ShippedUnit.GRAM, "0.001", true, "mg");
        add(measures, ShippedUnit.KILOGRAM, "1", false, "kg", "kilo", "kilogramm", "kilogram", "kilograms");
        add(measures, ShippedUnit.MILLILITRE, "1", true, "ml", "milliliter", "millilitre", "millilitres");
        add(measures, ShippedUnit.MILLILITRE, "10", false, "cl");
        add(measures, ShippedUnit.MILLILITRE, "100", false, "dl");
        add(measures, ShippedUnit.LITRE, "1", false, "l", "ltr", "liter", "litre", "litres", "liters");
        add(measures, ShippedUnit.PIECE, "1", false, "st", "stk", "stck", "stück", "stücke", "pc", "pcs", "piece",
                "pieces");
        return Map.copyOf(measures);
    }

    private static void add(Map<String, Measure> measures, ShippedUnit unit, String factor, boolean small,
            String... notations) {
        for (String notation : notations) {
            measures.put(notation, new Measure(unit, new BigDecimal(factor), small));
        }
    }

    static Optional<Content> read(String text) {
        Matcher amount = AMOUNT.matcher(text.length() > LONGEST_TEXT ? text.substring(0, LONGEST_TEXT) : text);
        while (amount.find()) {
            Measure measure = MEASURES.get(amount.group("measure").toLowerCase(Locale.ROOT));
            if (measure != null) {
                BigDecimal total = number(amount.group("number"), measure.small()).multiply(measure.factor())
                        .multiply(packs(amount.group("packs")));
                return content(total, measure.unit());
            }
        }
        return Optional.empty();
    }

    private static Optional<Content> content(BigDecimal total, ShippedUnit unit) {
        BigDecimal amount = total.setScale(SCALE, RoundingMode.HALF_UP);
        return amount.signum() == 0 || amount.compareTo(LARGEST) > 0 ? Optional.empty()
                : Optional.of(new Content(plain(amount), unit));
    }

    private static BigDecimal number(String text, boolean smallMeasure) {
        String digits = text.replaceAll("[ \\u00a0]", "");
        if (smallMeasure && THOUSANDS.matcher(digits).matches()) {
            return new BigDecimal(digits.replaceAll("[.,]", ""));
        }
        return new BigDecimal(digits.replace(',', '.'));
    }

    private static BigDecimal packs(String packs) {
        return PACK.matcher(packs).results().map(pack -> new BigDecimal(pack.group()))
                .reduce(BigDecimal.ONE, BigDecimal::multiply);
    }

    private static BigDecimal plain(BigDecimal value) {
        BigDecimal stripped = value.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
    }
}
