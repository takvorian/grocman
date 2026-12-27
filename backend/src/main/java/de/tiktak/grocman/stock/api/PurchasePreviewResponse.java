package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.common.api.UnitRef;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A purchase as it would be booked (FM-BK-7). */
public record PurchasePreviewResponse(Instant occurredAt,
        @Schema(description = "The key asked for, else the default key (FM-BK-4). Only a proposal: a booking without "
                + "keyId gets no key.")
        @Nullable BookingKeyRef key,
        @Schema(description = "The booking is refused without a key.") Boolean keyRequired,
        List<PurchasePreviewLineResponse> lines) {

    /** A line with its proposals; what is absent has none. */
    public record PurchasePreviewLineResponse(Ref product, @Nullable Long productBarcodeId,
            @Nullable BigDecimal amount, @Nullable UnitRef unit,
            @Schema(description = "Absent as long as no amount is given.") @Nullable StockAmountResponse stockAmount,
            @Schema(description = "Absent: the booking needs one.") @Nullable Ref location,
            @Nullable LocalDate dueDate, @Nullable LocalDate chillFrom, @Nullable LocalDate purchasedOn,
            @Nullable BigDecimal price,
            @Schema(description = "Price of one stock unit, rounded for display.") @Nullable BigDecimal pricePerUnit,
            @Nullable Ref store, Boolean opened, @Nullable Ref containerType, @Nullable BigDecimal tareWeight,
            @Nullable String note, @Nullable LocalDate openedOn, @Nullable LocalDate frozenOn,
            @Schema(description = StockApi.NOT_FREEZABLE) Boolean notFreezable) {
    }
}
