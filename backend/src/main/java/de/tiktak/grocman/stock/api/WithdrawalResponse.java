package de.tiktak.grocman.stock.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Answer of a consumption or spoilage (FM-BK-8, FM-BK-9): that of every booking, or with {@code preview=true} the
 * proposals.
 */
public record WithdrawalResponse(
        @Schema(description = "One row per entry taken from; two lines that take from the same entry share its row. "
                + "enteredAmount is the share of the entry in the amount entered; absent for a whole entry, for lines "
                + "in different units and for a share below 0.0001. Absent in a preview.")
        @Nullable StockTransactionResponse transaction,
        @Schema(description = "The entries taken from as they are now, in the order of the rows; a used up one has "
                + "closedAt. Empty in a preview.")
        List<StockEntryResponse> entries,
        @Schema(description = "Only with preview=true.") @Nullable WithdrawalPreviewResponse preview) {
}
