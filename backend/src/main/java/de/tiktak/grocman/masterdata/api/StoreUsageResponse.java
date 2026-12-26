package de.tiktak.grocman.masterdata.api;

/**
 * How a store is used (W10.1).
 *
 * @param products products with the store as default store
 * @param total all uses, these and others (barcodes, stock, prices, receipts, shopping lists); above 0 the store can
 *     only be deactivated
 */
public record StoreUsageResponse(Long products, Long total) {
}
