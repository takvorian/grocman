package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.api.UnitRef;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;

/** The sums of the journal over everything the filter finds (FM-BK-18). */
public record JournalTotalsResponse(
        @Schema(description = "Purchases, results of cooking and stock that was found. A corrected amount of an "
                + "existing entry is no receipt.") JournalTotalResponse receipts,
        JournalTotalResponse consumption, JournalTotalResponse spoilage) {

    /** One of the sums, not negative. */
    public record JournalTotalResponse(
            @Schema(description = "One per stock unit; empty without a booking.") List<JournalAmountResponse> amounts,
            @Schema(description = "What the rows with a price are worth, rounded once to 4 places.") BigDecimal value,
            @Schema(description = "Rows without a price, which value leaves out: above 0 it is incomplete.")
            Long rowsWithoutPrice) {
    }

    /** An amount in a stock unit. */
    public record JournalAmountResponse(BigDecimal amount, UnitRef unit) {
    }
}
