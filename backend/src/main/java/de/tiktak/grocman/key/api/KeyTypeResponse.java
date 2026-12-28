package de.tiktak.grocman.key.api;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.key.domain.KeyUsage;
import java.util.List;

/**
 * A key type (W22.1).
 *
 * @param system shipped; can be renamed but not deleted (FM-K-2)
 * @param required bookings of the assigned types must carry a key (FM-BK-4)
 * @param bookingTypes assigned booking types in declaration order; always empty for {@code PRODUCT}
 * @param keyCount number of keys, active or not
 * @param usageCount uses of its keys (W22.2, W22.4, FM-K-3): bookings, or products for {@code PRODUCT}; while a key is
 *     used the key type cannot be deleted (409 KEY_TYPE_IN_USE)
 */
public record KeyTypeResponse(Long id, Long version, String name, KeyUsage usage, Boolean system, Boolean required,
        List<BookingType> bookingTypes, Long keyCount, Long usageCount) {
}
