package de.tiktak.grocman.keys.domain;

import java.util.Set;

/**
 * The changeable part of a key type (W22.1, W22.3): everything but the usage, which is fixed at creation.
 *
 * @param required only for usage {@code BOOKING}
 * @param bookingTypes only for usage {@code BOOKING}; each must not belong to another key type
 */
public record KeyTypeChange(String name, boolean required, Set<BookingType> bookingTypes) {

    public KeyTypeChange {
        bookingTypes = Set.copyOf(bookingTypes);
    }
}
