package de.tiktak.grocman.keys.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.keys.domain.BookingType;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A booking type with what a booking dialog needs (FM-BK-4, API-BASE {@code GET /booking-types}).
 *
 * @param keyType its key type; {@code null} when it has none, i.e. it is free for a key type (W22.3)
 * @param required a booking of this type must carry a key
 * @param keys the active keys of the key type in sort order
 */
public record BookingTypeResponse(BookingType bookingType, @Nullable Ref keyType, Boolean required,
        List<BookingTypeKeyResponse> keys) {
}
