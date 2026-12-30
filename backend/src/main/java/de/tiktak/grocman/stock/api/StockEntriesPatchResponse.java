package de.tiktak.grocman.stock.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** Answer of {@code PATCH /api/v1/stock-entries} (W06.6), or with {@code preview=true} what it would do. */
public record StockEntriesPatchResponse(
        @Schema(description = "What was booked, in this order: the TRANSFER, then the INVENTORY transaction; empty "
                + "when nothing was a booking, and in a preview. Reverse them in the opposite order: the correction "
                + "of an entry blocks the reversal of its transfer. A reversal leaves container type, tare and note "
                + "as they are.")
        List<StockTransactionResponse> transactions,
        @Schema(description = "The entries as they are now, in the order of the request. Empty in a preview.")
        List<StockEntryResponse> entries,
        @Schema(description = "Only with preview=true.") @Nullable StockEntriesPreviewResponse preview) {
}
