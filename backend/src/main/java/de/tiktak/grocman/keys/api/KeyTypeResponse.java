package de.tiktak.grocman.keys.api;

import de.tiktak.grocman.keys.domain.BookingType;
import de.tiktak.grocman.keys.domain.KeyUsage;
import java.util.List;

/**
 * A key type (W22.1).
 *
 * @param system shipped; can be renamed but not deleted (FM-K-2)
 * @param required bookings of the assigned types must carry a key (FM-BK-4)
 * @param bookingTypes assigned booking types in declaration order; always empty for {@code PRODUCT}
 * @param keyCount number of keys, active or not
 */
public record KeyTypeResponse(Long id, Long version, String name, KeyUsage usage, Boolean system, Boolean required,
        List<BookingType> bookingTypes, Long keyCount) {
}
