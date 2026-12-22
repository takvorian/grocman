package de.tiktak.grocman.masterdata.api;

/**
 * How a location is used (W08.1, W08.3).
 *
 * @param stockEntries stock entries in the location
 * @param defaultLocationForProducts products that store new stock here by default
 * @param consumeLocationForProducts products consumed from here ("consume location for n products")
 * @param total all uses, these and others (e.g. product transitions); above 0 the location can only be deactivated
 */
public record LocationUsageResponse(Long stockEntries, Long defaultLocationForProducts,
        Long consumeLocationForProducts, Long total) {
}
