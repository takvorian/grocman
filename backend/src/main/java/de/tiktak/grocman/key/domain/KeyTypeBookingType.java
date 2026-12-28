package de.tiktak.grocman.key.domain;

import de.tiktak.grocman.common.domain.BookingType;
/** One assignment of a booking type to a key type (FM-BK-4), read for a whole page of key types at once. */
public record KeyTypeBookingType(Long keyTypeId, BookingType bookingType) {
}
