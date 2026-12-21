package de.tiktak.grocman.masterdata.api;

/**
 * A state of stock entries (W09.1); shown as "product, state" (FM-ST-2).
 *
 * @param color {@code #RRGGBB} in upper case
 */
public record StateResponse(Long id, Long version, String name, String color, Boolean active,
        StateUsageResponse usage) {
}
