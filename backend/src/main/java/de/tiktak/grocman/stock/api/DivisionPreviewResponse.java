package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.common.api.StockAmountResponse;
import de.tiktak.grocman.common.api.StockStateRef;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** An opening, a transfer or a split as it would be booked. */
public record DivisionPreviewResponse(Instant occurredAt,
        @Schema(description = StockApi.PROPOSED_KEY)
        @Nullable BookingKeyRef key,
        @Schema(description = StockApi.KEY_REQUIRED) Boolean keyRequired,
        @Schema(description = "One per entry of the request, in their order.")
        List<DivisionPreviewLineResponse> lines) {

    /** What becomes of one stock entry. */
    public record DivisionPreviewLineResponse(Long stockEntryId, Ref product,
            @Schema(description = "Absent: fresh.") @Nullable StockStateRef state,
            List<DivisionPreviewPartResponse> parts,
            @Schema(description = "What stays in the entry. Absent: the only part is the whole entry.")
            @Nullable DivisionPreviewPartResponse rest) {
    }

    /** A part with its proposals. */
    public record DivisionPreviewPartResponse(
            @Schema(description = "It becomes an entry of its own; false: it is the entry itself.") Boolean newEntry,
            StockAmountResponse stockAmount,
            @Schema(description = "Price of one stock unit, rounded for display. Absent: the entry has none.")
            @Nullable BigDecimal pricePerUnit,
            @Schema(description = "What it is worth, rounded once to 4 places.") @Nullable BigDecimal value,
            @Schema(description = "Where it is now.") Ref locationFrom, Ref location,
            @Schema(description = "The present one.") @Nullable LocalDate dueDateOld,
            @Schema(description = "The one given, else the proposal.") @Nullable LocalDate dueDate,
            @Schema(description = "The present one.") @Nullable LocalDate chillFromOld,
            @Schema(description = "With the chill mode DAYS_BEFORE_DUE it follows a due date that changes; otherwise "
                    + "it stays.")
            @Nullable LocalDate chillFrom, Boolean opened, @Nullable LocalDate openedOn,
            @Nullable LocalDate frozenOn, @Nullable Ref containerType, @Nullable BigDecimal tareWeight,
            @Schema(description = "It gets into a freezer (FM-BK-12).") Boolean freezing,
            @Schema(description = "It comes out of a freezer (FM-BK-12).") Boolean thawing,
            @Schema(description = StockApi.NOT_FREEZABLE) Boolean notFreezable) {
    }
}
