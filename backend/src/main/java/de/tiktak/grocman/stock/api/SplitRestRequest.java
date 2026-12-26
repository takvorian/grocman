package de.tiktak.grocman.stock.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/** What changes about the rest of a stock entry that is split (FM-BK-13). */
public record SplitRestRequest(
        @Schema(description = "Absent: it stays where it is.") @Nullable Long locationId,
        @Schema(description = "Absent: as the entry is. true: opened on the day of the booking, unless it was open "
                + "already; the due date stays, only an opening (POST /stock/openings) shortens it.")
        @Nullable Boolean opened,
        @Schema(description = "Absent: container type and tare of the entry. An empty object: in no container.")
        @Nullable @Valid SplitContainerRequest container,
        @Schema(description = "Proposal: as for a transfer when it gets into or out of a freezer; otherwise that of "
                + "the entry.")
        @Nullable LocalDate dueDate,
        @Schema(description = StockApi.FREEZER_RULE) @Nullable Boolean confirmNotFreezable) {
}
