package de.tiktak.grocman.common.error;

import de.tiktak.grocman.common.domain.BookingType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * A record that stands in the way of a request, as a problem names it in {@code blockedBy}.
 * Today that is always a stock transaction (FM-BK-3).
 */
@Schema(name = "BlockingRecord", description = "A record that stands in the way of the request.")
public record BlockingRecord(
        @Schema(description = "Id of the record, the stock transaction.") Long id,
        @Schema(description = "What was booked.") BookingType type,
        @Schema(description = "When it took place.") Instant occurredAt) {
}
