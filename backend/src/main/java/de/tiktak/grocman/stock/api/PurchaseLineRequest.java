package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.validation.Amount;
import de.tiktak.grocman.common.validation.Price;
import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.stock.domain.StockEntry;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/** A line of a purchase (FM-BK-7). Amount, unit and location may be missing in a preview only. */
public record PurchaseLineRequest(
        @NotNull Long productId,
        @Schema(description = "A barcode of the product: its package counts for the conversion of the amount.")
        @Nullable Long productBarcodeId,
        @Nullable @Positive @Amount BigDecimal amount,
        @Schema(description = "Id (digits only) or abbreviation. Proposal: the purchase unit of the product, else its "
                + "stock unit.")
        @Nullable @Size(max = PurchaseLineRequest.UNIT_MAX_LENGTH) String unit,
        @Schema(description = "Proposal: the default location of the product.") @Nullable Long locationId,
        @Schema(description = "Proposal: purchase date + defaultDueDays; opened, at most purchase date + "
                + "dueDaysAfterOpen; in a freezer the day of the booking + dueDaysAfterFreezing instead, "
                + "opened or not. "
                + "NEVER_EXPIRES for a product without due date.")
        @Nullable LocalDate dueDate,
        @Schema(description = "Proposal: by the chill rule of the product.") @Nullable LocalDate chillFrom,
        @Schema(description = "What the entered amount cost, not the price of one unit.")
        @Nullable @PositiveOrZero @Price BigDecimal price,
        @Nullable Long storeId,
        @Schema(description = "Proposal: the day of the booking. Never in the future (DATE_IN_FUTURE).")
        @Nullable LocalDate purchasedOn,
        @Schema(description = "Absent: false. Opened on the purchase date, without one on the day of the booking.")
        @Nullable Boolean opened,
        @Schema(description = "Proposal: the container type of the product.") @Nullable Long containerTypeId,
        @Schema(description = "In grams. Proposal: the tare of the container type, else that of the product.")
        @Nullable @PositiveOrZero @Amount BigDecimal tareWeight,
        @Nullable @Size(max = StockEntry.NOTE_MAX_LENGTH) @StorableText String note,
        @Schema(description = StockApi.FREEZER_RULE) @Nullable Boolean confirmNotFreezable) {

    static final int UNIT_MAX_LENGTH = 100;
}
