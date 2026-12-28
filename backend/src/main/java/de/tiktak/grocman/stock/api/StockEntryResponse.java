package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.common.api.StockAmountResponse;
import de.tiktak.grocman.common.api.StockStateRef;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/** A stock entry (FM-S-1). */
public record StockEntryResponse(Long id, Long version, Ref product,
        @Schema(description = "Absent: fresh.") @Nullable StockStateRef state,
        StockAmountResponse stockAmount, Ref location,
        @Schema(description = "Absent: never expires.") @Nullable LocalDate dueDate,
        @Schema(description = "Must be chilled from this day on (FM-CH-1).") @Nullable LocalDate chillFrom,
        @Nullable LocalDate purchasedOn,
        @Schema(description = "Price of one stock unit, rounded for display: never calculate with it, use value. "
                + "Absent as well, like value, for a used-up entry from before a change of the stock unit.")
        @Nullable BigDecimal pricePerUnit,
        @Schema(description = "What the whole amount is worth, rounded once to 4 places.") @Nullable BigDecimal value,
        @Nullable Ref store,
        @Schema(description = "The barcode it was bought with; absent also when that barcode was deleted.")
        @Nullable Long productBarcodeId,
        Boolean opened, @Nullable LocalDate openedOn, @Nullable LocalDate frozenOn, @Nullable Ref containerType,
        @Schema(description = "In grams.") @Nullable BigDecimal tareWeight, @Nullable String note,
        @Schema(description = "When the amount became 0; absent: in stock.") @Nullable Instant closedAt,
        @Schema(description = "Number in the system it was imported from.") @Nullable String externalRef,
        Instant createdAt) {
}
