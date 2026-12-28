package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.LastPrice;
import de.tiktak.grocman.masterdata.domain.PriceHistoryService;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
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

    /**
     * What entries are worth, and how far that is known.
     *
     * @param byEntry the values by the ids of the entries, not rounded for display
     * @param atLastPrice how many have no price of their own and count with the last one of the product
     * @param withoutPrice how many count with 0 because no price is known at all; a price of 0 is one
     */
    record Values(Map<Long, BigDecimal> byEntry, long atLastPrice, long withoutPrice) {

        BigDecimal total() {
            return EntryPrice.shown(byEntry.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add));
        }
    }

    Values of(Collection<OpenEntry> entries) {
        List<OpenEntry> unpriced = entries.stream().filter(entry -> entry.pricePerUnit() == null).toList();
        Map<Long, LastPrice> lastPrices = prices.lastPrices(unpriced.stream().map(OpenEntry::productId)
                .collect(Collectors.toSet()), null);
        long atLastPrice = unpriced.stream().filter(entry -> lastPrices.containsKey(entry.productId())).count();
        return new Values(entries.stream().collect(Collectors.toMap(OpenEntry::id,
                entry -> value(entry, lastPrices))), atLastPrice, unpriced.size() - atLastPrice);
    }

    private static BigDecimal value(OpenEntry entry, Map<Long, LastPrice> lastPrices) {
        if (entry.pricePerUnit() != null) {
            return EntryPrice.unrounded(entry.pricePerUnit(), entry.amount());
        }
        LastPrice last = lastPrices.get(entry.productId());
        return last == null ? BigDecimal.ZERO : last.unroundedPriceOf(entry.amount());
    }
}
