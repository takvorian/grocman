package de.tiktak.grocman.stock.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** A stock entry that is poured together with others (FM-BK-14). */
public record MergeEntryRequest(@NotNull Long stockEntryId,
        @Schema(description = "Of the stock entry as the user has seen it (CONCURRENT_MODIFICATION).")
        @NotNull Long version) {
}
