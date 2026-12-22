package de.tiktak.grocman.masterdata.api;

/**
 * What uses a product (FM-P-8).
 *
 * @param children products whose parent it is (FM-P-2)
 * @param stockEntries stock entries
 * @param bookings bookings
 * @param recipes recipe ingredients
 * @param shoppingItems shopping list items
 * @param total all uses, these and others; above 0 the product can only be deactivated
 */
public record ProductUsageResponse(Long children, Long stockEntries, Long bookings, Long recipes, Long shoppingItems,
        Long total) {
}
