package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * The last purchase of a product (W04.2).
 *
 * @param amount in {@code unit}, the stock unit the product had then (FM-U-6)
 * @param price of the whole amount, rounded once; {@code null}: no price was entered, or not for all of it
 */
public record LastPurchase(long transactionId, LocalDate date, @Nullable RecordRef store, BigDecimal amount,
        UnitSummary unit, @Nullable BigDecimal price) {
}
