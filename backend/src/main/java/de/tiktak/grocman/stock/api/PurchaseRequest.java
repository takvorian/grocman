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
 * Body of {@code POST /api/v1/stock/purchases} (FM-BK-7).
 *
 * @param lines each becomes a stock entry of its own, at most {@value #MAX_LINES}
 * @param keyId the key (FM-BK-4); required when the key type of purchases is
 * @param note of the transaction
 */
public record PurchaseRequest(
        @NotEmpty @Size(max = PurchaseRequest.MAX_LINES) List<@NotNull @Valid PurchaseLineRequest> lines,
        @Nullable Long keyId,
        @Schema(description = "When it was bought; absent: now. Up to 5 minutes ahead (a fast clock) counts as "
                + "now, later is DATE_IN_FUTURE.")
        @Nullable Instant occurredAt,
        @Nullable @Size(max = StockTransaction.NOTE_MAX_LENGTH) @StorableText String note,
        @Schema(description = "Absent or true: what a line leaves out gets the proposal the preview shows. false: it "
                + "stays empty, for a form that has shown the proposals already.")
        @Nullable Boolean useDefaults) {

    /** Most lines of one purchase. */
    static final int MAX_LINES = 200;
}
