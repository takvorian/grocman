package de.tiktak.grocman.stock.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Answer of {@code POST /api/v1/stock/corrections}: that of every booking, or with {@code preview=true} what would be
 * booked.
 */
public record CorrectionResponse(
        @Schema(description = "Absent in a preview.") @Nullable StockTransactionResponse transaction,
        @Schema(description = "The entries after the correction, in the order of the lines; empty in a preview.")
        List<StockEntryResponse> entries,
        @Schema(description = "Only with preview=true.") @Nullable CorrectionPreviewResponse preview) {
}
