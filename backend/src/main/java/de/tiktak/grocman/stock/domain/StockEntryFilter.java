package de.tiktak.grocman.stock.domain;

import org.jspecify.annotations.Nullable;

/**
 * Filter of the list of stock entries; {@code null} means "any".
 *
 * @param open {@code true}: entries in stock, {@code false}: closed ones (FM-S-2)
 */
public record StockEntryFilter(@Nullable Long productId, @Nullable Long locationId, @Nullable Long stateId,
        boolean open) {
}
