package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.common.api.StockAmountResponse;
import de.tiktak.grocman.common.api.UnitRef;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A purchase as it would be booked (FM-BK-7). */
public record PurchasePreviewResponse(Instant occurredAt,
        @Schema(description = StockApi.PROPOSED_KEY)
        @Nullable BookingKeyRef key,
        @Schema(description = StockApi.KEY_REQUIRED) Boolean keyRequired,
        List<PurchasePreviewLineResponse> lines) {

    /** A line with its proposals; what is absent has none. */
    public record PurchasePreviewLineResponse(Ref product, @Nullable Long productBarcodeId,
            @Nullable BigDecimal amount, @Nullable UnitRef unit,
            @Schema(description = "Absent as long as no amount is given.") @Nullable StockAmountResponse stockAmount,
            @Schema(description = "Absent: the booking needs one.") @Nullable Ref location,
            @Nullable LocalDate dueDate, @Nullable LocalDate chillFrom, @Nullable LocalDate purchasedOn,
            @Nullable BigDecimal price,
            @Schema(description = "Price of one stock unit, rounded for display. Absent without price: what a proposed "
                    + "price comes to is proposedPricePerUnit.")
            @Nullable BigDecimal pricePerUnit,
            @Nullable Ref store, Boolean opened, @Nullable Ref containerType, @Nullable BigDecimal tareWeight,
            @Nullable String note, @Nullable LocalDate openedOn, @Nullable LocalDate frozenOn,
            @Schema(description = StockApi.NOT_FREEZABLE) Boolean notFreezable,
            @Schema(description = "Only for a line with an amount and no price, and not with useDefaults=false: what "
                    + "the amount probably costs (FM-PR-5). The first that is known: the last price of the barcode at "
                    + "the store of the line; that of the product at this store; for whole packages of the barcode "
                    + "its last price; the last price of the product at any store. A booking does not take it by "
                    + "itself: send it as price.")
            @Nullable PriceProposalResponse priceProposal,
            @Schema(description = "What priceProposal comes to for one stock unit, rounded for display; like it, never "
                    + "booked by itself. Absent without priceProposal.")
            @Nullable BigDecimal proposedPricePerUnit) {
    }

    /** A price that is proposed, not one that would be booked. */
    @Schema(name = "PriceProposalResponse")
    public record PriceProposalResponse(@Schema(description = "Of the whole amount, like price.") BigDecimal price,
            @Schema(description = "The day of the price it is calculated from. Absent: the last price of the barcode.")
            @Nullable LocalDate date,
            @Schema(description = "The store of that price; absent: unknown.") @Nullable Ref store) {
    }
}
