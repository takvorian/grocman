package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.stock.domain.StockEntryBulkService;
import de.tiktak.grocman.stock.domain.StockTransaction;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code PATCH /api/v1/stock-entries} (W06.6): several stock entries changed together, all or nothing.
 *
 * @param entries each entry at most once, at most {@value StockEntryBulkService#MAX_ENTRIES}
 * @param note of the transactions, not of the entries
 */
public record StockEntriesPatchRequest(
        @NotEmpty @Size(max = StockEntryBulkService.MAX_ENTRIES)
        List<@NotNull @Valid StockEntryEditRequest> entries,
        @Schema(description = "The key of the TRANSFER transaction (FM-BK-4). Ignored when nothing is moved.")
        @Nullable Long transferKeyId,
        @Schema(description = "The key of the INVENTORY transaction (FM-BK-4); required as shipped. Ignored when no "
                + "date is set right.")
        @Nullable Long correctionKeyId,
        @Schema(description = StockApi.OCCURRED_AT_RULE) @Nullable Instant occurredAt,
        @Schema(description = "Of the transactions, not of the entries.")
        @Nullable @Size(max = StockTransaction.NOTE_MAX_LENGTH) @StorableText String note,
        @Schema(description = StockApi.KEEP_DUE_DATE) @Nullable Boolean useDefaults) {
}
