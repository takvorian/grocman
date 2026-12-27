package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.stock.domain.BookingReferenceType;
import de.tiktak.grocman.stock.domain.StockTransaction;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code POST /api/v1/stock/consumptions} (FM-BK-8).
 *
 * @param keyId the key (FM-BK-4); required when the key type of consumptions is
 * @param note of the transaction
 */
public record ConsumptionRequest(
        @NotEmpty @Size(max = PurchaseRequest.MAX_LINES) List<@NotNull @Valid ConsumptionLineRequest> lines,
        @Nullable Long keyId,
        @Schema(description = "When it happened; absent: now. Up to 5 minutes ahead (a fast clock) counts as now, "
                + "later is DATE_IN_FUTURE.")
        @Nullable Instant occurredAt,
        @Nullable @Size(max = StockTransaction.NOTE_MAX_LENGTH) @StorableText String note,
        @Schema(description = WithdrawalApi.REFERENCE_RULE) @Nullable BookingReferenceType referenceType,
        @Schema(description = "Id of the record of referenceType.") @Nullable @Positive Long referenceId) {
}
