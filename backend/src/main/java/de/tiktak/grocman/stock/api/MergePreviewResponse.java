package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.common.api.StockAmountResponse;
import de.tiktak.grocman.common.api.StockStateRef;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/** A merge as it would be booked (FM-BK-14). */
public record MergePreviewResponse(Instant occurredAt,
        @Schema(description = StockApi.PROPOSED_KEY)
        @Nullable BookingKeyRef key,
        @Schema(description = StockApi.KEY_REQUIRED) Boolean keyRequired,
        Ref product, @Schema(description = "Absent: fresh.") @Nullable StockStateRef state,
        @Schema(description = "The one asked for, else the one with the largest amount.") Long targetEntryId,
        @Schema(description = "What dueDateRule EARLIEST gives at this location; absent: no entry has a due date.")
        @Nullable LocalDate dueDateEarliest,
        @Schema(description = "What dueDateRule LATEST gives.") @Nullable LocalDate dueDateLatest,
        @Schema(description = "The target after the booking.") MergePreviewResultResponse result) {

    /** What comes out. */
    public record MergePreviewResultResponse(StockAmountResponse stockAmount, Ref location,
            @Schema(description = "The one given, else that of the rule.") @Nullable LocalDate dueDate,
            @Schema(description = "The earliest; with the chill mode DAYS_BEFORE_DUE it follows a due date that is not "
                    + "the earliest of the entries.")
            @Nullable LocalDate chillFrom,
            @Schema(description = "The earliest.") @Nullable LocalDate purchasedOn,
            @Schema(description = "The mean of the entries, weighted by their amounts, rounded for display. Absent "
                    + "when one of them has no price.")
            @Nullable BigDecimal pricePerUnit,
            @Schema(description = "What it is worth, rounded once to 4 places.") @Nullable BigDecimal value,
            @Schema(description = "Some, but not all, of the entries have a price: the result has none, because a "
                    + "mean would invent one for the others.")
            Boolean priceMissing,
            @Schema(description = "Absent unless all entries have the same.") @Nullable Ref store,
            @Schema(description = "Absent unless all entries have the same.") @Nullable Long productBarcodeId,
            @Schema(description = "One of the entries is opened.") Boolean opened,
            @Schema(description = "The earliest.") @Nullable LocalDate openedOn, @Nullable LocalDate frozenOn,
            @Schema(description = "That of the target.") @Nullable Ref containerType,
            @Schema(description = "That of the target, in grams; a merge does not change it. When the result is "
                    + "put into another container, change the entry afterwards.") @Nullable BigDecimal tareWeight,
            @Schema(description = "That of the target.") @Nullable String note,
            @Schema(description = "Some of it gets into a freezer (FM-BK-12).") Boolean freezing,
            @Schema(description = "Some of it comes out of a freezer (FM-BK-12).") Boolean thawing,
            @Schema(description = StockApi.NOT_FREEZABLE) Boolean notFreezable) {
    }
}
