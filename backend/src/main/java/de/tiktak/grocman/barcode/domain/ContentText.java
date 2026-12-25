package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Reads the content of a package from the text on it (FM-BC-2): {@code 500 g}, {@code 6 x 0,33 l}, {@code 100 g x 4},
 * {@code 1 000 ml}, {@code 250g / 8.8 oz}.
 *
 * <p>A wrong amount is worse than none, because the conversion of the package is made from it (W05.3). So the whole
 * text must be understood: a fraction, a range, "ca.", a drained weight or any other word gives no amount. The same
 * content stated several times ({@code 6 x 0,33 l = 1,98 l}) must agree.
 *
 * <p>Comma and full stop both separate decimals. One followed by exactly three digits can also separate thousands; then
 * the reading counts that is plausible for a single package: {@code 1.500 kg} is one and a half, {@code 453.592 g} no
 * half ton. {@code 1.500 g} can be a spice or a sack of flour, so it gives no amount. Nobody writes three decimal
 * places for pieces: {@code 1.000 Stück} are a thousand.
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

    /** A kind of measure with what a single package holds of it, in g, ml or pieces. */
    private enum Dimension {
        WEIGHT(1, 50_000), VOLUME(1, 50_000), COUNT(1, 10_000);

        private final BigDecimal smallestPackage;
        private final BigDecimal largestPackage;

        Dimension(long smallestPackage, long largestPackage) {
            this.smallestPackage = BigDecimal.valueOf(smallestPackage);
            this.largestPackage = BigDecimal.valueOf(largestPackage);
        }

        boolean isPlausible(BigDecimal base) {
            return base.compareTo(smallestPackage) >= 0 && base.compareTo(largestPackage) <= 0;
        }
    }

    /**
     * A notation.
     *
     * @param base how many g, ml or pieces it stands for
     * @param unit the shipped unit it is given in; {@code null}: only compared with the others in the text
     * @param unitFactor how many of that unit it stands for
     */
    private record Measure(Dimension dimension, BigDecimal base, @Nullable ShippedUnit unit, BigDecimal unitFactor) {

        boolean isPlausible(BigDecimal amount) {
            return dimension.isPlausible(amount.multiply(base));
        }
    }

    private record Statement(BigDecimal amount, Measure measure) {

        BigDecimal base() {
            return amount.multiply(measure.base());
        }

        /** Ounces and pounds are printed rounded, everything else has to be equal. */
        boolean agreesWith(Statement other) {
            if (measure.dimension() != other.measure().dimension()) {
                return false;
            }
            BigDecimal tolerance = measure.unit() == null || other.measure().unit() == null
                    ? base().multiply(IMPERIAL_TOLERANCE) : BigDecimal.ZERO;
            return base().subtract(other.base()).abs().compareTo(tolerance) <= 0;
        }
    }

    private static final int SCALE = 4;
    /** A ton in grams; more is no package. */
    private static final BigDecimal LARGEST = BigDecimal.valueOf(1_000_000);
    private static final BigDecimal IMPERIAL_TOLERANCE = new BigDecimal("0.05");
    private static final String TIMES = "\\s*[x×✕*]\\s*";
    private static final String NUMBER = "\\d{1,3}(?: \\d{3})+|\\d{1,7}(?:[.,]\\d{1,4})?";
    private static final Pattern STATEMENT = Pattern.compile("(?<before>(?:\\d{1,3}" + TIMES + "){0,3})(?<number>"
            + NUMBER + ")\\s?(?<measure>fl\\.? ?oz|\\p{L}{1,12})\\.?(?<after>(?:" + TIMES + "\\d{1,3}){0,3})");
    /** Words that change nothing about the amount that follows. */
    private static final Pattern INTRODUCTION = Pattern.compile("^(?:(?:inhalt|nettoinhalt|füllmenge|nettofüllmenge|"
            + "nettogewicht|netto|contents?|net (?:wt|weight|contents?)|net)\\.?:? ?|[e℮] )");
    /** The sign for average contents, and a single package. */
    private static final Pattern ADDITION = Pattern.compile(" ?℮$| e$| (?:netto|net|packung|pack|beutel|tüte|dose|glas|"
            + "flasche|becher|tafel|bag|can|jar|bottle|bar)$");
    /** Between two statements of the same content. */
    private static final Pattern SEPARATOR = Pattern.compile(" ?[/=(|;] ?|, ");
    private static final Pattern PACK = Pattern.compile("\\d+");
    private static final Pattern THREE_DECIMALS = Pattern.compile("\\d+[.,]\\d{3}");
    private static final Pattern THOUSANDS = Pattern.compile("[1-9]\\d{0,2}[.,]\\d{3}");
    private static final Map<String, Measure> MEASURES = measures();

    private ContentText() {
    }

    private static Map<String, Measure> measures() {
        Map<String, Measure> measures = new HashMap<>();
        add(measures, metric(Dimension.WEIGHT, "1", ShippedUnit.GRAM, "1"), "g", "gr", "gramm", "gram", "grams",
                "gramme", "grammes");
        add(measures, metric(Dimension.WEIGHT, "0.001", ShippedUnit.GRAM, "0.001"), "mg");
        add(measures, metric(Dimension.WEIGHT, "1000", ShippedUnit.KILOGRAM, "1"), "kg", "kilo", "kilogramm",
                "kilogram", "kilograms");
        add(measures, metric(Dimension.VOLUME, "1", ShippedUnit.MILLILITRE, "1"), "ml", "milliliter", "millilitre",
                "millilitres", "milliliters");
        add(measures, metric(Dimension.VOLUME, "10", ShippedUnit.MILLILITRE, "10"), "cl");
        add(measures, metric(Dimension.VOLUME, "100", ShippedUnit.MILLILITRE, "100"), "dl");
        add(measures, metric(Dimension.VOLUME, "1000", ShippedUnit.LITRE, "1"), "l", "ltr", "liter", "litre", "litres",
                "liters");
        add(measures, metric(Dimension.COUNT, "1", ShippedUnit.PIECE, "1"), "st", "stk", "stck", "stück", "stücke",
                "pc", "pcs", "piece", "pieces");
        add(measures, imperial(Dimension.WEIGHT, "28.35"), "oz");
        add(measures, imperial(Dimension.WEIGHT, "453.6"), "lb", "lbs");
        add(measures, imperial(Dimension.VOLUME, "29.57"), "floz");
        return Map.copyOf(measures);
    }

    private static Measure metric(Dimension dimension, String base, ShippedUnit unit, String unitFactor) {
        return new Measure(dimension, new BigDecimal(base), unit, new BigDecimal(unitFactor));
    }

    private static Measure imperial(Dimension dimension, String base) {
        return new Measure(dimension, new BigDecimal(base), null, BigDecimal.ONE);
    }

    private static void add(Map<String, Measure> measures, Measure measure, String... notations) {
        for (String notation : notations) {
            measures.put(notation, measure);
        }
    }

    /** Empty for a text that is not understood completely, and for one that may have been cut off. */
    static Optional<Content> read(String text) {
        if (text.length() >= ServiceProduct.TEXT_MAX_LENGTH) {
            return Optional.empty();
        }
        List<Statement> statements = new ArrayList<>();
        for (String part : SEPARATOR.split(plain(text), -1)) {
            Optional<Statement> statement = statement(part.strip());
            if (statement.isEmpty()) {
                return Optional.empty();
            }
            statements.add(statement.get());
        }
        Statement first = statements.getFirst();
        return statements.stream().allMatch(first::agreesWith)
                ? statements.stream().filter(statement -> statement.measure().unit() != null).findFirst()
                        .flatMap(ContentText::content)
                : Optional.empty();
    }

    /** Lower case, single spaces, without what may stand around an amount. */
    private static String plain(String text) {
        String plain = text.toLowerCase(Locale.ROOT).replaceAll("[\\p{Zs}\\s]+", " ").strip().replaceAll("\\)$", "");
        return ADDITION.matcher(INTRODUCTION.matcher(plain).replaceFirst("")).replaceFirst("");
    }

    private static Optional<Statement> statement(String text) {
        Matcher matcher = STATEMENT.matcher(text);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        return Optional.ofNullable(MEASURES.get(matcher.group("measure").replaceAll("[. ]", "")))
                .flatMap(measure -> number(matcher.group("number"), measure).map(number -> new Statement(number
                        .multiply(packs(matcher.group("before"))).multiply(packs(matcher.group("after"))), measure)))
                .filter(ContentText::isPossible);
    }

    private static boolean isPossible(Statement statement) {
        return statement.amount().signum() > 0 && statement.base().compareTo(LARGEST) <= 0
                && (isWhole(statement.amount()) || statement.measure().dimension() != Dimension.COUNT);
    }

    private static boolean isWhole(BigDecimal amount) {
        return amount.stripTrailingZeros().scale() <= 0;
    }

    private static Optional<Content> content(Statement statement) {
        BigDecimal amount = statement.amount().multiply(statement.measure().unitFactor())
                .setScale(SCALE, RoundingMode.HALF_UP).stripTrailingZeros();
        return amount.signum() == 0 ? Optional.empty()
                : Optional.of(new Content(amount.scale() < 0 ? amount.setScale(0) : amount,
                        statement.measure().unit()));
    }

    /** Empty when the separator can mean decimals as well as thousands and the size of a package does not decide. */
    private static Optional<BigDecimal> number(String text, Measure measure) {
        String digits = text.replace(" ", "");
        BigDecimal decimal = new BigDecimal(digits.replace(',', '.'));
        boolean countWithDecimals = measure.dimension() == Dimension.COUNT && THREE_DECIMALS.matcher(digits).matches();
        if (!THOUSANDS.matcher(digits).matches()) {
            return countWithDecimals ? Optional.empty() : Optional.of(decimal);
        }
        BigDecimal thousands = new BigDecimal(digits.replaceAll("[.,]", ""));
        boolean decimalPossible = !countWithDecimals && measure.isPlausible(decimal);
        if (decimalPossible == measure.isPlausible(thousands)) {
            return Optional.empty();
        }
        return Optional.of(decimalPossible ? decimal : thousands);
    }

    private static BigDecimal packs(String packs) {
        return PACK.matcher(packs).results().map(pack -> new BigDecimal(pack.group()))
                .reduce(BigDecimal.ONE, BigDecimal::multiply);
    }
}
