package de.tiktak.grocman.masterdata.api;

/**
 * A tag of a product, shown as coloured badge (FM-K-4).
 *
 * @param color {@code #RRGGBB} in upper case
 * @param active {@code false}: the key is no longer offered but stays on the products that have it
 */
public record ProductKeyResponse(Long id, String name, String color, Boolean active) {
}
