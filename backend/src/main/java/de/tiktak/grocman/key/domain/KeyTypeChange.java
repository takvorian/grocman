package de.tiktak.grocman.key.domain;

import de.tiktak.grocman.common.domain.BookingType;
import java.util.List;

/**
 * The changeable part of a key type (W22.1, W22.3): everything but the usage, which is fixed at creation.
 *
 * @param required only for usage {@code BOOKING}
 * @param bookingTypes only for usage {@code BOOKING}; each at most once and not belonging to another key type
 */
public record KeyTypeChange(String name, boolean required, List<BookingType> bookingTypes) {

    public KeyTypeChange {
        bookingTypes = List.copyOf(bookingTypes);
    }
}
