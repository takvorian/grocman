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
 * Body of {@code POST /api/v1/stock/state-changes} (FM-BK-15).
 *
 * @param lines each entry at most once, at most {@value #MAX_LINES}
 * @param keyId the key (FM-BK-4); required when the key type of state changes is
 * @param note of the transaction
 */
public record StateChangeRequest(
        @NotEmpty @Size(max = StateChangeRequest.MAX_LINES) List<@NotNull @Valid StateChangeLineRequest> lines,
        @Nullable Long keyId,
        @Schema(description = StockApi.OCCURRED_AT_RULE)
        @Nullable Instant occurredAt,
        @Nullable @Size(max = StockTransaction.NOTE_MAX_LENGTH) @StorableText String note,
        @Schema(description = "Absent or true: a due date and a location that are left out get the proposals the "
                + "preview shows. false: they stay as they are, for a form that has shown the proposals already.")
        @Nullable Boolean useDefaults) {

    /** Most lines of one booking. */
    static final int MAX_LINES = 200;
}
