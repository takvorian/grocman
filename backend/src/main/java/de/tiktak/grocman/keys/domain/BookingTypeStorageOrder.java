package de.tiktak.grocman.keys.domain;

import java.util.Comparator;

/**
 * Orders booking types as the unique index {@code uk_key_type_booking_type} orders the stored names (H9). Key types
 * insert their assignments in this order, so two requests claiming the same free booking types wait for each other
 * instead of deadlocking: with gap locks (MariaDB), an insert below a record another transaction waits for would
 * close a cycle, and ascending inserts never do that.
 */
public class BookingTypeStorageOrder implements Comparator<BookingType> {

    @Override
    public int compare(BookingType first, BookingType second) {
        return first.name().compareTo(second.name());
    }
}
