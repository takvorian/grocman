package de.tiktak.grocman.stock.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * What another system says about one of its stock entries (FM-IMP-3), in the terms of GrocMan. Records a preview only
 * plans have ids below 0.
 *
 * @param entry the entry of GrocMan it is; {@code null}: none yet
 * @param amount above 0, in {@code unitId}, as exactly as the other system knows it
 * @param unitId the unit of the other system
 * @param stockUnitId stock unit of the product, for a preview the one after the import
 * @param locationId {@code null} only in a preview that still has to ask for it
 * @param dueDate {@code null}: never expires (D35)
 * @param pricePerUnit of one {@code unitId}; {@code null}: not known
 * @param pricePerUnitUnreadable the other system has a price nobody can use: an entry that is there keeps its own
 * @param note only for a new entry
 * @param externalRef its number in the other system
 */
public record SourceStock(@Nullable KnownStock entry, long productId, BigDecimal amount, long unitId, long stockUnitId,
        @Nullable Long locationId, @Nullable LocalDate dueDate, boolean opened, @Nullable LocalDate openedOn,
        @Nullable LocalDate purchasedOn, @Nullable BigDecimal pricePerUnit, boolean pricePerUnitUnreadable,
        @Nullable Long storeId, @Nullable String note, String externalRef) {
}
