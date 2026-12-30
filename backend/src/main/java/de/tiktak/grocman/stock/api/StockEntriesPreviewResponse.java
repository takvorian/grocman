package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.api.Ref;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A common change of several stock entries as it would be made (W06.6). */
public record StockEntriesPreviewResponse(Instant occurredAt,
        @Schema(description = "Absent: nothing is moved.") @Nullable StockEntriesPreviewBookingResponse transfer,
        @Schema(description = "Absent: no date is set right.") @Nullable StockEntriesPreviewBookingResponse correction,
        @Schema(description = "One per entry of the request, in their order.")
        List<StockEntryPreviewResponse> entries) {

    /** A transaction that would be booked. */
    public record StockEntriesPreviewBookingResponse(
            @Schema(description = "The key asked for, else the default key (FM-BK-4). Only a proposal: without "
                    + "transferKeyId or correctionKeyId the transaction gets no key.")
            @Nullable BookingKeyRef key,
            @Schema(description = StockApi.KEY_REQUIRED) Boolean keyRequired) {
    }

    /** An entry as it would be, beside what a booking changes. */
    public record StockEntryPreviewResponse(Long stockEntryId, Ref product,
            @Schema(description = "It has a row in the transfer.") Boolean transferred,
            @Schema(description = "It has a row in the correction.") Boolean corrected,
            @Schema(description = "Where it is now.") Ref locationFrom, Ref location,
            @Schema(description = "The present one.") @Nullable LocalDate dueDateOld,
            @Schema(description = "The one given, else the proposal of the transfer.") @Nullable LocalDate dueDate,
            @Schema(description = "The present one.") @Nullable LocalDate chillFromOld, @Nullable LocalDate chillFrom,
            @Nullable LocalDate frozenOn, @Nullable Ref containerType, @Nullable BigDecimal tareWeight,
            @Nullable String note,
            @Schema(description = "It gets into a freezer (FM-BK-12).") Boolean freezing,
            @Schema(description = "It comes out of a freezer (FM-BK-12).") Boolean thawing,
            @Schema(description = StockApi.NOT_FREEZABLE) Boolean notFreezable) {
    }
}
