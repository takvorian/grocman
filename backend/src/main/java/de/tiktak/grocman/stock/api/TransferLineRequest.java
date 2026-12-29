package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.validation.Amount;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/** A stock entry or a part of it that goes to another location (FM-BK-11). */
public record TransferLineRequest(
        @NotNull Long stockEntryId,
        @Schema(description = StockApi.SEEN_VERSION) @Nullable Long version,
        @Schema(description = StockApi.WHOLE_AMOUNT) @Nullable @Positive @Amount BigDecimal amount,
        @Schema(description = StockApi.UNIT_RULE)
        @Nullable @Size(max = PurchaseLineRequest.UNIT_MAX_LENGTH) String unit,
        @Schema(description = "An active location other than that of the entry (SAME_LOCATION).")
        @NotNull Long locationId,
        @Schema(description = "Proposal: into a freezer the day of the booking + dueDaysAfterFreezing, out of one + "
                + "dueDaysAfterThawing, opened stock at most + dueDaysAfterOpen; otherwise, "
                + "and without these days, unchanged.")
        @Nullable LocalDate dueDate,
        @Schema(description = StockApi.FREEZER_RULE) @Nullable Boolean confirmNotFreezable) {
}
