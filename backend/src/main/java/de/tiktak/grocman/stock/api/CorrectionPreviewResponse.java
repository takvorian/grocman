package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.common.api.StockAmountResponse;
import de.tiktak.grocman.common.api.StockStateRef;
import de.tiktak.grocman.common.api.UnitRef;
import de.tiktak.grocman.stock.domain.CorrectionWarning;
import de.tiktak.grocman.stock.domain.StockStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A correction as it would be booked (FM-BK-16). */
public record CorrectionPreviewResponse(Instant occurredAt,
        @Schema(description = StockApi.PROPOSED_KEY)
        @Nullable BookingKeyRef key,
        @Schema(description = StockApi.KEY_REQUIRED) Boolean keyRequired,
        List<CorrectionPreviewLineResponse> lines) {

    /** One entry before and after. */
    public record CorrectionPreviewLineResponse(
            @Schema(description = "Absent: stock that was found.") @Nullable Long stockEntryId, Ref product,
            @Schema(description = "Absent: stock that was found.") @Nullable CorrectedContentResponse before,
            CorrectedContentResponse after,
            @Schema(description = "With its sign, in unit; 0 when only dates change. Absent as long as stock that was "
                    + "found has no amount.")
            @Nullable BigDecimal difference,
            @Schema(description = "The stock unit.") UnitRef unit,
            @Schema(description = "The same difference in the unit the amount was entered in, rounded to 4 places. "
                    + "Absent without an entered amount, or when it is too small for that unit.")
            @Nullable BigDecimal enteredDifference,
            @Schema(description = "The unit the amount was entered in; for stock that was found without an amount the "
                    + "unit given or proposed.")
            @Nullable UnitRef enteredUnit,
            @Schema(description = "What the difference is worth, with its sign. Absent: the entry has no price, or "
                    + "no difference is there.")
            @Nullable BigDecimal value,
            @Schema(description = "Only stock that was found: " + StockApi.NOT_FREEZABLE) Boolean notFreezable,
            @Schema(description = "CLOSES_ENTRY: the amount becomes 0, only a reversal opens the entry again. "
                    + "It refuses nothing.")
            List<CorrectionWarning> warnings) {
    }

    /** The entry at one moment. */
    public record CorrectedContentResponse(
            @Schema(description = "Absent as long as stock that was found has no amount.")
            @Nullable StockAmountResponse stockAmount,
            @Schema(description = "Absent: fresh.") @Nullable StockStateRef state,
            @Schema(description = "Absent: none given for stock that was found and none to propose; the booking needs "
                    + "one.")
            @Nullable Ref location, @Nullable LocalDate dueDate, @Nullable LocalDate chillFrom,
            @Nullable LocalDate purchasedOn,
            @Schema(description = "Price of one stock unit, rounded for display.") @Nullable BigDecimal pricePerUnit,
            @Schema(description = "What the whole amount is worth.") @Nullable BigDecimal value, Boolean opened,
            @Nullable LocalDate openedOn, @Nullable LocalDate frozenOn, @Nullable Ref containerType,
            @Nullable BigDecimal tareWeight,
            @Schema(description = "Computed for today in the time zone of the installation, as in the stock overview: "
                    + "EXPIRED, EXPIRING (never both), TO_CHILL, OPENED. Empty once nothing is left.")
            List<StockStatus> statuses) {
    }
}
