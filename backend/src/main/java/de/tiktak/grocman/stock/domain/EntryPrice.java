package de.tiktak.grocman.stock.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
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

    /** A price of one stock unit that is known already, as it is kept. */
    static @Nullable BigDecimal stored(@Nullable BigDecimal pricePerUnit) {
        return pricePerUnit == null ? null : pricePerUnit.setScale(SCALE, RoundingMode.HALF_UP);
    }

    /** An amount with the price of one stock unit of it. */
    record Share(@Nullable BigDecimal pricePerUnit, BigDecimal amount) {

        static Share of(EntryContent content) {
            return new Share(content.pricePerUnit(), content.amount());
        }
    }

    /**
     * The price of one stock unit of a mixture (FM-BK-14): the sum of the values divided by the sum of the amounts,
     * exact until the only rounding. {@code null} when a share has no price: nobody knows what the mixture cost, and
     * the mean of the others would invent a price for it. A price of 0 is a price.
     *
     * @param shares at least one, with amounts above 0
     */
    static @Nullable BigDecimal mean(List<Share> shares) {
        BigDecimal value = BigDecimal.ZERO;
        BigDecimal amount = BigDecimal.ZERO;
        for (Share share : shares) {
            if (share.pricePerUnit() == null) {
                return null;
            }
            value = value.add(unrounded(share.pricePerUnit(), share.amount()));
            amount = amount.add(share.amount());
        }
        return perUnit(value, amount);
    }

    /**
     * The price of one stock unit when {@code taken} becomes {@code result}, above 0, and the value stays (FM-ST-4).
     * It may be too large to be stored ({@link #isStorable}).
     */
    static @Nullable BigDecimal ofResult(@Nullable BigDecimal pricePerUnit, BigDecimal taken, BigDecimal result) {
        return pricePerUnit == null ? null : perUnit(unrounded(pricePerUnit, taken), result);
    }

    static boolean isStorable(@Nullable BigDecimal pricePerUnit) {
        return pricePerUnit == null || pricePerUnit.precision() - pricePerUnit.scale() <= PRECISION - SCALE;
    }

    /** What {@code amount} is worth; of a negative amount the negative value. */
    static @Nullable BigDecimal value(@Nullable BigDecimal pricePerUnit, BigDecimal amount) {
        return pricePerUnit == null ? null : shown(unrounded(pricePerUnit, amount));
    }

    /** What {@code amount} is worth, for a sum that is rounded once at its end. */
    static BigDecimal unrounded(BigDecimal pricePerUnit, BigDecimal amount) {
        return pricePerUnit.multiply(amount);
    }

    /**
     * What a booking added to the value of an entry, negative for what it took: the exact value afterwards minus the
     * exact value before, rounded once. A booking can change the price as well (FM-BK-14, FM-ST-4), so this is not the
     * amount of the booking times a price. {@code null} when one side has no price.
     *
     * @param before {@code null}: the entry was not there
     */
    static @Nullable BigDecimal valueChange(@Nullable Share before, Share after) {
        if (after.pricePerUnit() == null || before != null && before.pricePerUnit() == null) {
            return null;
        }
        BigDecimal valueAfter = unrounded(after.pricePerUnit(), after.amount());
        return shown(before == null ? valueAfter
                : valueAfter.subtract(unrounded(before.pricePerUnit(), before.amount())));
    }

    /** A price as users see it. */
    static @Nullable BigDecimal shown(@Nullable BigDecimal price) {
        return price == null ? null : price.setScale(SHOWN_SCALE, RoundingMode.HALF_UP);
    }
}
