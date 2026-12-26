package de.tiktak.grocman.masterdata.api;

/**
 * How a product group is used (W10.3).
 *
 * @param products products in the group
 * @param total all uses; above 0 the group can only be deactivated
 */
public record ProductGroupUsageResponse(Long products, Long total) {
}
