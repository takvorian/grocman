package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The key figures of a price history (FM-PR-6), calculated from the prices as shown, so that they can be verified with
 * the table of the entries.
 *
 * @param count the entries that count
 * @param mean unweighted, rounded half up to the decimal places of a price
 * @param change last price less the first one of the period; 0 for a single entry
 * @param changePercent {@code change} in percent of the first price; {@code null} when that is 0
 */
public record PriceStatistics(int count, BigDecimal last, BigDecimal lowest, BigDecimal highest, BigDecimal mean,
        BigDecimal change, @Nullable BigDecimal changePercent) {

    private static final int PERCENT_SCALE = 2;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    /**
     * @param prices those that count, oldest first
     * @return empty without prices
     */
    static Optional<PriceStatistics> of(List<BigDecimal> prices) {
        if (prices.isEmpty()) {
            return Optional.empty();
        }
        BigDecimal first = prices.getFirst();
        BigDecimal last = prices.getLast();
        BigDecimal sum = prices.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal mean = sum.divide(BigDecimal.valueOf(prices.size()), ProductPrice.PRICE_SCALE,
                RoundingMode.HALF_UP);
        BigDecimal change = last.subtract(first);
        return Optional.of(new PriceStatistics(prices.size(), last, Collections.min(prices), Collections.max(prices),
                mean, change, percent(change, first)));
    }

    private static @Nullable BigDecimal percent(BigDecimal change, BigDecimal first) {
        return first.signum() == 0 ? null
                : change.multiply(HUNDRED).divide(first, PERCENT_SCALE, RoundingMode.HALF_UP);
    }
}
