package de.tiktak.grocman.stock.domain;

import java.time.Instant;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/**
 * When a row of a purchase was bought (W04.2).
 *
 * @param purchasedOn {@code null}: left out, then the day of the booking counts, as in the price history
 */
public record PurchaseDay(long transactionId, long rowId, @Nullable LocalDate purchasedOn, Instant occurredAt) {
}
