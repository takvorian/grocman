package de.tiktak.grocman.importing.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * A conversion of Grocy: 1 {@code from} = {@code factor} x {@code to}. Grocy keeps both
 * directions as rows of their own and derives one from the other.
 *
 * @param from number of the unit in Grocy; 0 when it names none
 * @param factor as Grocy keeps it; {@code null} when it is no number above 0
 * @param unreadable {@code null} when all of it can be read
 */
record GrocyConversion(long id, long from, long to, @Nullable BigDecimal factor, @Nullable Unreadable unreadable) {

    /** The first value of a row that cannot be read: without it nobody knows what the row says. */
    record Unreadable(String column, String sent) {
    }

    /** Decimal places and digits before them that GrocMan keeps of a factor ({@code DECIMAL(18,6)}). */
    static final int SCALE = 6;
    private static final int INTEGER_DIGITS = 12;
    private static final String PRODUCT = "product_id";
    private static final String FROM = "from_qu_id";
    private static final String TO = "to_qu_id";
    private static final String FACTOR = "factor";

    /** Those that count for every product. */
    static List<GrocyConversion> read(List<GrocyRow> rows) {
        return rows.stream().filter(row -> !isOfProduct(row)).map(GrocyConversion::of).toList();
    }

    /** Those of single products, by the number of the product; 0 when that is none. */
    static Map<Long, List<GrocyConversion>> readOfProducts(List<GrocyRow> rows) {
        return rows.stream().filter(GrocyConversion::isOfProduct).collect(Collectors.groupingBy(
                row -> row.reference(PRODUCT).orElse(0), TreeMap::new,
                Collectors.mapping(GrocyConversion::of, Collectors.toList())));
    }

    /** Also one whose product cannot be read: it does not count for every product. */
    private static boolean isOfProduct(GrocyRow row) {
        String product = row.text(PRODUCT);
        return row.isUnreadableText(PRODUCT) || product != null && !product.isBlank();
    }

    private static GrocyConversion of(GrocyRow row) {
        BigDecimal factor = row.number(FACTOR);
        return new GrocyConversion(row.id(), row.reference(FROM).orElse(0), row.reference(TO).orElse(0),
                factor == null || factor.signum() <= 0 ? null : factor, unreadable(row));
    }

    private static @Nullable Unreadable unreadable(GrocyRow row) {
        return Stream.concat(Stream.of(PRODUCT, FROM, TO).filter(row::isUnreadableReference),
                Stream.of(FACTOR).filter(row::isUnreadable)).findFirst()
                .map(column -> new Unreadable(column, row.asSent(column))).orElse(null);
    }

    /** The factor as GrocMan stores it; {@code null} when it cannot. */
    @Nullable BigDecimal storableFactor() {
        return factor == null ? null : storable(factor.setScale(SCALE, RoundingMode.HALF_UP));
    }

    /** The factor of the other direction as GrocMan stores it; {@code null} when it cannot. */
    @Nullable BigDecimal storableReciprocal() {
        return factor == null ? null : storable(BigDecimal.ONE.divide(factor, SCALE, RoundingMode.HALF_UP));
    }

    private static @Nullable BigDecimal storable(BigDecimal rounded) {
        return rounded.signum() > 0 && rounded.precision() - rounded.scale() <= INTEGER_DIGITS ? rounded : null;
    }

    /** Whether the row of the opposite direction says the same, apart from what GrocMan rounds away. */
    boolean fitsOpposite(GrocyConversion opposite) {
        return isSame(storableReciprocal(), opposite.storableFactor())
                || isSame(opposite.storableReciprocal(), storableFactor());
    }

    private static boolean isSame(@Nullable BigDecimal one, @Nullable BigDecimal other) {
        return one != null && other != null && one.compareTo(other) == 0;
    }

    boolean isExact() {
        BigDecimal stored = storableFactor();
        return stored != null && factor != null && stored.compareTo(factor) == 0;
    }

    /** Grocy creates such conversions by itself when a product gets another unit. */
    boolean isOneToOne() {
        BigDecimal stored = storableFactor();
        return stored != null && stored.compareTo(BigDecimal.ONE) == 0;
    }
}
