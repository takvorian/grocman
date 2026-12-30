package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.validation.Amount;
import de.tiktak.grocman.common.validation.Price;
import de.tiktak.grocman.common.validation.StorableText;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/** A stock entry created with its product (FM-P-6): the line of a purchase, without a product. */
public record InitialStockLineRequest(
        @Schema(description = "The code of one of barcodes: its package counts for the conversion of the "
                + "amount. Any other code is BARCODE_NOT_LISTED; empty: none.")
        @Nullable @Size(max = InitialStockLineRequest.CODE_MAX_LENGTH) @StorableText String barcode,
        @Schema(description = "createProduct needs it (NOT_NULL); previewProduct shows the other proposals without it.")
        @Nullable @NotNull(groups = Creation.class) @Positive @Amount BigDecimal amount,
        @Schema(description = "Id (digits only) or abbreviation. Proposal: the purchase unit of the product, else its "
                + "stock unit.")
        @Nullable @Size(max = InitialStockLineRequest.UNIT_MAX_LENGTH) String unit,
        @Schema(description = "Proposal: the default location of the product.") @Nullable Long locationId,
        @Schema(description = "Proposal: like a line of bookPurchase.") @Nullable LocalDate dueDate,
        @Schema(description = "Proposal: by the chill rule of the product.") @Nullable LocalDate chillFrom,
        @Schema(description = "What the entered amount cost, not the price of one unit. It goes into the price history "
                + "only with type PURCHASE.")
        @Nullable @PositiveOrZero @Price BigDecimal price,
        @Nullable Long storeId,
        @Schema(description = "Proposal: the day of the booking. Never in the future (DATE_IN_FUTURE).")
        @Nullable LocalDate purchasedOn,
        @Schema(description = "Absent: false.") @Nullable Boolean opened,
        @Schema(description = "Proposal: the container type of the product.") @Nullable Long containerTypeId,
        @Schema(description = "In grams. Proposal: the tare of the container type, else that of the product.")
        @Nullable @PositiveOrZero @Amount BigDecimal tareWeight,
        @Nullable @Size(max = InitialStockLineRequest.NOTE_MAX_LENGTH) @StorableText String note,
        @Schema(description = "Needed to put a product that is not freezable into a freezer (NOT_FREEZABLE).")
        @Nullable Boolean confirmNotFreezable) {

    static final int CODE_MAX_LENGTH = 100;
    static final int UNIT_MAX_LENGTH = 100;
    static final int NOTE_MAX_LENGTH = 500;
}
