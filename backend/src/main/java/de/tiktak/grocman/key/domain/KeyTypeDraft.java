package de.tiktak.grocman.key.domain;

import de.tiktak.grocman.common.domain.BookingType;
import java.util.List;

/**
 * A new key type (W22.3).
 *
 * @param usage fixed after creation
 * @param required only for usage {@code BOOKING}
 * @param bookingTypes only for usage {@code BOOKING}; each at most once and not belonging to another key type
 */
public record KeyTypeDraft(String name, KeyUsage usage, boolean required, List<BookingType> bookingTypes) {

    public KeyTypeDraft {
        bookingTypes = List.copyOf(bookingTypes);
    }
}
