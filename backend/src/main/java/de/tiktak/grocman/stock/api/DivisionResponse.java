package de.tiktak.grocman.stock.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Answer of an opening, a transfer or a split (FM-BK-10, FM-BK-11, FM-BK-13): that of every booking, or with
 * {@code preview=true} the proposals.
 */
public record DivisionResponse(
        @Schema(description = "Absent in a preview.") @Nullable StockTransactionResponse transaction,
        @Schema(description = "The entries as they are now, in the order of the rows: per entry of the request first "
                + "the entry itself, then the ones made from its parts (entryCreated in the row). Empty in a preview.")
        List<StockEntryResponse> entries,
        @Schema(description = "Only with preview=true.") @Nullable DivisionPreviewResponse preview) {
}
