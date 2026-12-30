package de.tiktak.grocman.importing.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A conversion of Grocy that belongs to no product: 1 {@code from} = {@code factor} x {@code to}. Grocy keeps both
 * directions as rows of their own and derives one from the other.
 *
 * @param from number of the unit in Grocy; 0 when it names none
 * @param factor as Grocy keeps it; {@code null} when it is no number above 0
 */
record GrocyConversion(long id, long from, long to, @Nullable BigDecimal factor) {

    /** Decimal places and digits before them that GrocMan keeps of a factor ({@code DECIMAL(18,6)}). */
    static final int SCALE = 6;
    private static final int INTEGER_DIGITS = 12;

    static List<GrocyConversion> read(List<GrocyRow> rows) {
        List<GrocyConversion> conversions = new ArrayList<>();
        for (GrocyRow row : rows) {
            if (row.text("product_id") == null) {
                BigDecimal factor = row.number("factor");
                conversions.add(new GrocyConversion(row.id(), row.reference("from_qu_id").orElse(0),
                        row.reference("to_qu_id").orElse(0),
                        factor == null || factor.signum() <= 0 ? null : factor));
            }
        }
        return conversions;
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
