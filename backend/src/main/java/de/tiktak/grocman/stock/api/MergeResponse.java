package de.tiktak.grocman.stock.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** Answer of a merge (FM-BK-14): that of every booking, or with {@code preview=true} the proposals. */
public record MergeResponse(
        @Schema(description = "Absent in a preview.") @Nullable StockTransactionResponse transaction,
        @Schema(description = "The entries as they are now, in the order of the rows: first the target, then the "
                + "others, which are used up. Empty in a preview.")
        List<StockEntryResponse> entries,
        @Schema(description = "Only with preview=true.") @Nullable MergePreviewResponse preview) {
}
