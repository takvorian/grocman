package de.tiktak.grocman.stock.api;

import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/** Somebody who has booked, a choice of the filter {@code userId} of the journal (W21.1). */
public record JournalUserResponse(Long id,
        @Schema(description = "The display name. Absent: the user was deleted.") @Nullable String name) {
}
