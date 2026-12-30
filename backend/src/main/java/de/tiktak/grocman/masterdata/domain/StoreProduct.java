package de.tiktak.grocman.masterdata.domain;

/** A product at a store: what {@link PriceHistoryService#lastPricesAtStores} finds prices for. */
public record StoreProduct(long storeId, long productId) {
}
