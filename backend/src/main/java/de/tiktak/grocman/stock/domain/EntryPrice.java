package de.tiktak.grocman.stock.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.jspecify.annotations.Nullable;

/**
 * The only place that calculates with the price of a stock entry (FM-BK-7). The price of one stock unit is kept with 16
 * decimal places, as a step of a calculation: the price paid comes back exactly for every amount that can be stored
 * (an error of half a unit in the last place, times less than 10^11, stays far below the fourth place). What users see
 * is rounded once, half up, to 4 places; a rounded price per unit is never calculated with.
 */
final class EntryPrice {

    static final int PRECISION = 30;
    static final int SCALE = 16;
    private static final int SHOWN_SCALE = 4;

    private EntryPrice() {
    }

    /** The price of one stock unit when {@code amount}, above 0, cost {@code price}. */
    static @Nullable BigDecimal perUnit(@Nullable BigDecimal price, BigDecimal amount) {
        return price == null ? null : price.divide(amount, SCALE, RoundingMode.HALF_UP);
    }

    /** What {@code amount} is worth; of a negative amount the negative value. */
    static @Nullable BigDecimal value(@Nullable BigDecimal pricePerUnit, BigDecimal amount) {
        return pricePerUnit == null ? null : shown(unrounded(pricePerUnit, amount));
    }

    /** What {@code amount} is worth, for a sum that is rounded once at its end. */
    static BigDecimal unrounded(BigDecimal pricePerUnit, BigDecimal amount) {
        return pricePerUnit.multiply(amount);
    }

    /** A price as users see it. */
    static @Nullable BigDecimal shown(@Nullable BigDecimal price) {
        return price == null ? null : price.setScale(SHOWN_SCALE, RoundingMode.HALF_UP);
    }
}
