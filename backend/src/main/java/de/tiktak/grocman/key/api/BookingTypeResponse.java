package de.tiktak.grocman.key.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.common.domain.BookingType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A booking type with what a booking dialog needs (FM-BK-4, API-BASE {@code GET /booking-types}).
 *
 * @param keyType its key type; absent when it has none, i.e. it is free for a key type (W22.3)
 * @param required a booking of this type must carry a key
 * @param keys the active keys of the key type in sort order
 * @param initialStockKey the key initial stock gets by itself when it is booked as this type (FM-P-6); absent for a
 *     booking type it is never booked as
 */
public record BookingTypeResponse(BookingType bookingType, @Nullable Ref keyType, Boolean required,
        List<BookingTypeKeyResponse> keys,
        @Schema(description = "The key the initial stock of a new product gets by itself when it is booked as this "
                + "type without keyId, and whether it can. Absent: initial stock is never booked as this type.")
        @Nullable InitialStockKeyResponse initialStockKey) {
}
