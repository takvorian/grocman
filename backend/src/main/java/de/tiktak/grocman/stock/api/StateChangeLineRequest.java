package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.validation.Amount;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/** A stock entry or a part of it that gets another state (FM-BK-15). */
public record StateChangeLineRequest(
        @NotNull Long stockEntryId,
        @Schema(description = StockApi.SEEN_VERSION) @Nullable Long version,
        @Schema(description = "An active action the product has in the present state of the entry "
                + "(STATE_CHANGE_NOT_POSSIBLE): its transition gives the new state and the proposals.")
        @NotNull Long actionId,
        @Schema(description = StockApi.WHOLE_AMOUNT) @Nullable @Positive @Amount BigDecimal amount,
        @Schema(description = StockApi.UNIT_RULE)
        @Nullable @Size(max = PurchaseLineRequest.UNIT_MAX_LENGTH) String unit,
        @Schema(description = "What comes out; absent: amount times the yield factor of the transition. Its value is "
                + "that of amount in any case. The row of the result keeps it as entered; when the whole entry is "
                + "changed there is only one row, which keeps amount instead.")
        @Nullable @Valid StateChangeResultRequest resultAmount,
        @Schema(description = "Proposal by the transition: KEEP the present one, REPLACE the day of the booking + "
                + "dueDays, EARLIEST the earlier of the two. The days of the product for freezing and thawing count "
                + "with KEEP, and for freezing also when locationId is a freezer the transition does not name.")
        @Nullable LocalDate dueDate,
        @Schema(description = "Proposal: the target location of the transition if it is active, else unchanged.")
        @Nullable Long locationId,
        @Schema(description = StockApi.FREEZER_RULE) @Nullable Boolean confirmNotFreezable) {
}
