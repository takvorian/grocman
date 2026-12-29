package de.tiktak.grocman.key.domain;

import org.jspecify.annotations.Nullable;

/**
 * A booking type as the list of all shows it.
 *
 * @param initialStockKey {@code null} for a booking type that initial stock is never booked as (FM-P-6)
 */
public record ListedBookingType(BookingTypeSetup setup, @Nullable InitialStockKey initialStockKey) {
}
