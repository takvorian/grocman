package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.stock.persistence.StockOverviewRepository;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Reads everything in stock and gives it its status (FM-S-3): the only source of the overview, the lists and the
 * counters. The stock of a household is small enough to be judged as a whole; the minimum stock needs conversions and
 * child products, which no query can compute.
 */
@Component
class StockAssessment {

    private final StockOverviewRepository repository;
    private final MinimumStocks minimumStocks;

    StockAssessment(StockOverviewRepository repository, MinimumStocks minimumStocks) {
        this.repository = repository;
        this.minimumStocks = minimumStocks;
    }

    /** Every product, whether there is anything of it or not. Runs in the transaction of its caller. */
    List<AssessedProduct> products(StatusRules rules) {
        HouseStock stock = new HouseStock(repository.findProducts(), repository.findOpenEntries());
        Map<Long, MinimumStock> minimums = minimumStocks.of(stock, rules);
        return stock.products().stream()
                .map(product -> assess(product, stock, minimums.get(product.id()), rules)).toList();
    }

    private static AssessedProduct assess(StockedProduct product, HouseStock stock, @Nullable MinimumStock minimum,
            StatusRules rules) {
        List<AssessedEntry> entries = stock.entriesOf(product).stream()
                .map(entry -> new AssessedEntry(entry, product, rules.of(entry, product.dueType()),
                        rules.isToDiscard(entry, product.dueType()))).toList();
        return new AssessedProduct(product, entries, statuses(product, stock, minimum), minimum);
    }

    private static Set<StockStatus> statuses(StockedProduct product, HouseStock stock,
            @Nullable MinimumStock minimum) {
        Set<StockStatus> statuses = EnumSet.noneOf(StockStatus.class);
        if (minimum != null && minimum.isBelow()) {
            statuses.add(StockStatus.BELOW_MIN);
        }
        if (product.canBeOutOfStock() && !stock.isInStock(product)) {
            statuses.add(StockStatus.OUT_OF_STOCK);
        }
        return Collections.unmodifiableSet(statuses);
    }
}
