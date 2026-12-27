package de.tiktak.grocman.stock.domain;

import java.util.Set;

/**
 * An entry in stock with its status (FM-S-3).
 *
 * @param statuses those of the entry, none of its product
 * @param discard past its use-by date (FM-S-6)
 */
record AssessedEntry(OpenEntry entry, StockedProduct product, Set<StockStatus> statuses, boolean discard) {
}
