package de.tiktak.grocman.masterdata.domain;

/** A barcode at a store: what {@link PriceHistoryService#lastPricesOfBarcodes} finds prices for. */
public record StoreBarcode(long storeId, long productBarcodeId) {
}
