package de.tiktak.grocman.key.domain;

import de.tiktak.grocman.common.domain.BookingType;
import java.util.Set;

/**
 * A key type as read after the transaction (W22.1).
 *
 * @param bookingTypes the assigned booking types in declaration order (FM-BK-4)
 * @param keyCount number of its keys, active or not
 * @param usageCount uses of its keys over all {@link KeyUsageCounter}s (FM-K-3): bookings or products
 */
public record KeyTypeView(long id, long version, String name, KeyUsage usage, boolean system, boolean required,
        Set<BookingType> bookingTypes, long keyCount, long usageCount) {

    public KeyTypeView {
        bookingTypes = Set.copyOf(bookingTypes);
    }

    static KeyTypeView of(KeyType type, KeyCounts counts) {
        return of(type, type.getBookingTypes(), counts);
    }

    /** With booking types loaded separately (H11: one query for a whole page instead of one per key type). */
    static KeyTypeView of(KeyType type, Set<BookingType> bookingTypes, KeyCounts counts) {
        return new KeyTypeView(type.getId(), type.getVersion(), type.getName(), type.getUsage(), type.isSystem(),
                type.isRequired(), bookingTypes, counts.keys(), counts.uses());
    }
}
