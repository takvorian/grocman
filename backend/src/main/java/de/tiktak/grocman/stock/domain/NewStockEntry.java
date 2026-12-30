package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.Product;
import org.jspecify.annotations.Nullable;

/**
 * A stock entry a booking creates; everything has been checked.
 *
 * @param externalRef number of the entry in the system it was imported from
 */
record NewStockEntry(Product product, EntryContent content, @Nullable String note, @Nullable String externalRef) {
}
