package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.LastPrice;
import de.tiktak.grocman.masterdata.domain.PriceHistoryService;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * The one place that says what stock is worth (FM-S-7): the amount times the price of the entry, without one the last
 * known price of the product (FM-PR-5), else 0. Values are added up unrounded; {@link EntryPrice#shown} rounds a sum
 * once.
 */
@Component
class StockValues {

    private final PriceHistoryService prices;

    StockValues(PriceHistoryService prices) {
        this.prices = prices;
    }

    /** The values of the entries by their ids, not rounded for display. */
    Map<Long, BigDecimal> of(Collection<OpenEntry> entries) {
        Map<Long, LastPrice> lastPrices = prices.lastPrices(entries.stream()
                .filter(entry -> entry.pricePerUnit() == null).map(OpenEntry::productId)
                .collect(Collectors.toSet()), null);
        return entries.stream().collect(Collectors.toMap(OpenEntry::id, entry -> value(entry, lastPrices)));
    }

    private static BigDecimal value(OpenEntry entry, Map<Long, LastPrice> lastPrices) {
        if (entry.pricePerUnit() != null) {
            return EntryPrice.unrounded(entry.pricePerUnit(), entry.amount());
        }
        LastPrice last = lastPrices.get(entry.productId());
        return last == null ? BigDecimal.ZERO : last.unroundedPriceOf(entry.amount());
    }
}
