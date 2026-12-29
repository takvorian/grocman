package de.tiktak.grocman.stock.domain;

import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * Filter of the list of stock entries; {@code null} means "any".
 *
 * @param dueFrom first due date, inclusive; with it or {@code dueTo} an entry without due date does not match
 * @param dueTo last due date, inclusive
 * @param open {@code true}: entries in stock, {@code false}: closed ones (FM-S-2)
 */
public record StockEntryFilter(@Nullable Long productId, @Nullable Long locationId, @Nullable Long stateId,
        @Nullable Long containerTypeId, @Nullable Boolean opened, @Nullable LocalDate dueFrom,
        @Nullable LocalDate dueTo, boolean open) {
}
