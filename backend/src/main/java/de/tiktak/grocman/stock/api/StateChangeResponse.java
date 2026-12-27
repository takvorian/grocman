package de.tiktak.grocman.stock.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** Answer of a state change (FM-BK-15): that of every booking, or with {@code preview=true} the proposals. */
public record StateChangeResponse(
        @Schema(description = "Absent in a preview.") @Nullable StockTransactionResponse transaction,
        @Schema(description = "The entries as they are now, in the order of the rows: per line first the entry itself, "
                + "then, unless it changed as a whole, the one with what came out. Empty in a preview.")
        List<StockEntryResponse> entries,
        @Schema(description = "Only with preview=true.") @Nullable StateChangePreviewResponse preview) {
}
