package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.validation.StorableText;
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
 * Body of {@code POST /api/v1/stock/splits} (FM-BK-13).
 *
 * @param parts at most {@value #MAX_PARTS}
 * @param keyId the key (FM-BK-4); required when the key type of splits is
 * @param note of the transaction
 */
public record SplitRequest(
        @NotNull Long stockEntryId,
        @Schema(description = StockApi.SEEN_VERSION) @Nullable Long version,
        @Schema(description = "The parts taken out: each becomes an entry of its own. What they leave stays in the "
                + "entry and has no amount here, so nothing gets lost by rounding; something has to stay "
                + "(SPLIT_NOTHING_LEFT).")
        @NotEmpty @Size(max = SplitRequest.MAX_PARTS) List<@NotNull @Valid SplitPartRequest> parts,
        @Schema(description = "What changes about the rest; absent: nothing.") @Nullable @Valid SplitRestRequest rest,
        @Nullable Long keyId,
        @Schema(description = StockApi.OCCURRED_AT_RULE)
        @Nullable Instant occurredAt,
        @Nullable @Size(max = StockTransaction.NOTE_MAX_LENGTH) @StorableText String note,
        @Schema(description = StockApi.KEEP_DUE_DATE) @Nullable Boolean useDefaults) {

    /** Most parts taken out at once. */
    static final int MAX_PARTS = 100;
}
