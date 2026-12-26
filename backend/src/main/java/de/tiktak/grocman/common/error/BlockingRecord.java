package de.tiktak.grocman.common.error;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * A record that stands in the way of a request, as a problem names it in {@code blockedBy}.
 *
 * @param type what it is, a code such as a booking type
 */
@Schema(name = "BlockingRecord", description = "A record that stands in the way of the request.")
public record BlockingRecord(
        @Schema(description = "Id of the record, e.g. of a stock transaction.") Long id,
        @Schema(description = "What it is, e.g. the booking type CONSUME.") String type,
        @Schema(description = "When it took place.") Instant occurredAt) {
}
