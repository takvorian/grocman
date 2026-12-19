package de.tiktak.grocman.keys.domain;

import java.util.Set;

/**
 * A key type as read after the transaction (W22.1).
 *
 * @param bookingTypes the assigned booking types in declaration order (FM-BK-4)
 * @param keyCount number of its keys, active or not
 */
public record KeyTypeView(long id, long version, String name, KeyUsage usage, boolean system, boolean required,
        Set<BookingType> bookingTypes, long keyCount) {

    public KeyTypeView {
        bookingTypes = Set.copyOf(bookingTypes);
    }

    static KeyTypeView of(KeyType type, long keyCount) {
        return of(type, type.getBookingTypes(), keyCount);
    }

    /** With booking types loaded separately (H11: one query for a whole page instead of one per key type). */
    static KeyTypeView of(KeyType type, Set<BookingType> bookingTypes, long keyCount) {
        return new KeyTypeView(type.getId(), type.getVersion(), type.getName(), type.getUsage(), type.isSystem(),
                type.isRequired(), bookingTypes, keyCount);
    }
}
