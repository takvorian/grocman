package de.tiktak.grocman.keys.domain;

import java.util.Set;

/**
 * A new key type (W22.3).
 *
 * @param usage fixed after creation
 * @param required only for usage {@code BOOKING}
 * @param bookingTypes only for usage {@code BOOKING}; each must not belong to another key type
 */
public record KeyTypeDraft(String name, KeyUsage usage, boolean required, Set<BookingType> bookingTypes) {

    public KeyTypeDraft {
        bookingTypes = Set.copyOf(bookingTypes);
    }
}
