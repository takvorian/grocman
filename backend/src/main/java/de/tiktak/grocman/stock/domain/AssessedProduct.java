package de.tiktak.grocman.stock.domain;

import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * A product with its status (FM-S-3) and its entries in stock.
 *
 * @param statuses those of the product, none of its entries
 * @param minimum {@code null}: it has no minimum stock
 */
record AssessedProduct(StockedProduct product, List<AssessedEntry> entries, Set<StockStatus> statuses,
        @Nullable MinimumStock minimum) {
}
