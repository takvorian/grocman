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

/** A part of a stock entry that becomes an entry of its own (FM-BK-13); what is left out is inherited. */
public record SplitPartRequest(
        @NotNull @Positive @Amount BigDecimal amount,
        @Schema(description = StockApi.UNIT_RULE)
        @NotNull @Size(max = PurchaseLineRequest.UNIT_MAX_LENGTH) String unit,
        @Schema(description = "Absent: it stays where it is.") @Nullable Long locationId,
        @Schema(description = "Absent: as the entry is. true: opened on the day of the booking, unless it was open "
                + "already, with the due date of an opening (POST /stock/openings). false: not opened, also where "
                + "the entry is; the due date stays.")
        @Nullable Boolean opened,
        @Schema(description = "Absent: container type and tare of the entry. An empty object: in no container.")
        @Nullable @Valid SplitContainerRequest container,
        @Schema(description = "Proposal: as for an opening when it is opened, as for a transfer when it gets into or "
                + "out of a freezer; otherwise that of the entry.")
        @Nullable LocalDate dueDate,
        @Schema(description = StockApi.FREEZER_RULE) @Nullable Boolean confirmNotFreezable) {
}
