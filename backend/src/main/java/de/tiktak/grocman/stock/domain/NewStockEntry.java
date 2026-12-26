package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.Store;
import org.jspecify.annotations.Nullable;

/**
 * A stock entry a booking creates; everything has been checked.
 *
 * @param productBarcodeId the barcode it was bought with, information only
 * @param externalRef number of the entry in the system it was imported from
 */
record NewStockEntry(Product product, EntryContent content, @Nullable Store store, @Nullable Long productBarcodeId,
        @Nullable String note, @Nullable String externalRef) {
}
