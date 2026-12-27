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
 * Body of {@code POST /api/v1/stock/transfers} (FM-BK-11).
 *
 * @param lines each entry at most once, at most {@value #MAX_LINES}
 * @param keyId the key (FM-BK-4); required when the key type of transfers is
 * @param note of the transaction
 */
public record TransferRequest(
        @NotEmpty @Size(max = TransferRequest.MAX_LINES) List<@NotNull @Valid TransferLineRequest> lines,
        @Nullable Long keyId,
        @Schema(description = StockApi.OCCURRED_AT_RULE)
        @Nullable Instant occurredAt,
        @Nullable @Size(max = StockTransaction.NOTE_MAX_LENGTH) @StorableText String note,
        @Schema(description = StockApi.KEEP_DUE_DATE) @Nullable Boolean useDefaults) {

    /** Most lines of one transfer. */
    static final int MAX_LINES = 200;
}
