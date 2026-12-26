package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * The key figures of a price history (FM-PR-6), each calculated from the prices before they are rounded and rounded
 * once itself: 0.0026 and 0.0025 per g may well be 2.55 and 2.54 per kg.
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
     * @param prices those that count, oldest first, not rounded
     * @return empty without prices
     */
    static Optional<PriceStatistics> of(List<Quotient> prices) {
        if (prices.isEmpty()) {
            return Optional.empty();
        }
        Quotient first = prices.getFirst();
        Quotient change = prices.getLast().minus(first);
        List<BigDecimal> shown = prices.stream().map(PriceStatistics::shown).toList();
        return Optional.of(new PriceStatistics(prices.size(), shown.getLast(), Collections.min(shown),
                Collections.max(shown), shown(mean(prices)), shown(change),
                first.isZero() ? null : change.times(HUNDRED).dividedBy(first).rounded(PERCENT_SCALE)));
    }

    private static BigDecimal shown(Quotient price) {
        return price.rounded(ProductPrice.PRICE_SCALE);
    }

    /** Adds the prices of packages with the same content first, which keeps the numbers short. */
    private static Quotient mean(List<Quotient> prices) {
        Map<BigDecimal, Quotient> sums = new LinkedHashMap<>();
        prices.forEach(price -> sums.merge(price.divisor().stripTrailingZeros(), price, Quotient::plus));
        return sums.values().stream().reduce(Quotient.ZERO, Quotient::plus)
                .dividedBy(new Quotient(BigDecimal.valueOf(prices.size()), BigDecimal.ONE));
    }
}
