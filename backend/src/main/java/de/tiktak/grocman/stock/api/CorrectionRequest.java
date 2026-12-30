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
 * Body of {@code POST /api/v1/stock/corrections} (FM-BK-16).
 *
 * @param lines each sets one entry right or creates one, at most {@value #MAX_LINES}
 * @param keyId the reason (FM-BK-4), a key of the key type of corrections; required as shipped
 * @param note of the transaction
 */
public record CorrectionRequest(
        @NotEmpty @Size(max = CorrectionRequest.MAX_LINES) List<@NotNull @Valid CorrectionLineRequest> lines,
        @Nullable Long keyId,
        @Schema(description = "When it was found out; absent: now. Up to 5 minutes ahead (a fast clock) counts as now, "
                + "later is DATE_IN_FUTURE.")
        @Nullable Instant occurredAt,
        @Nullable @Size(max = StockTransaction.NOTE_MAX_LENGTH) @StorableText String note,
        @Schema(description = "Only for stock that was found. Absent or true: what a line leaves out gets the proposal "
                + "the preview shows. false: it stays empty.")
        @Nullable Boolean useDefaults) {

    /** Most lines of one correction. */
    static final int MAX_LINES = 200;
}
