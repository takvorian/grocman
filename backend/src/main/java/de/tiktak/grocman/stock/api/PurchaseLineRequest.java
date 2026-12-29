package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.validation.Amount;
import de.tiktak.grocman.common.validation.Price;
import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.masterdata.domain.NamedRecord;
import de.tiktak.grocman.stock.domain.EmptyField;
import de.tiktak.grocman.stock.domain.StockEntry;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** A line of a purchase (FM-BK-7). Amount, unit and location may be missing in a preview only. */
@RecordsGivenOnce
public record PurchaseLineRequest(
        @Schema(description = "Required, unless productName is given (NOT_NULL).") @Nullable Long productId,
        @Schema(description = StockApi.NAME_RULE + "productId.")
        @Nullable @Size(max = NamedRecord.NAME_MAX_LENGTH) @StorableText String productName,
        @Schema(description = "A barcode of the product: its package counts for the conversion of the amount.")
        @Nullable Long productBarcodeId,
        @Nullable @Positive @Amount BigDecimal amount,
        @Schema(description = "Id (digits only) or abbreviation. Proposal: the purchase unit of the product, else its "
                + "stock unit; the preview proposes the purchase unit only if it converts for this line, and a "
                + "booking without a unit is CONVERSION_NOT_FOUND where it does not.")
        @Nullable @Size(max = PurchaseLineRequest.UNIT_MAX_LENGTH) String unit,
        @Schema(description = StockApi.NAME_RULE + "unit; the name or the abbreviation of a unit.")
        @Nullable @Size(max = NamedRecord.NAME_MAX_LENGTH) @StorableText String unitName,
        @Schema(description = "Proposal: the default location of the product.") @Nullable Long locationId,
        @Schema(description = StockApi.NAME_RULE + "locationId.")
        @Nullable @Size(max = NamedRecord.NAME_MAX_LENGTH) @StorableText String locationName,
        @Schema(description = "Proposal: purchase date + defaultDueDays; opened, at most purchase date + "
                + "dueDaysAfterOpen; in a freezer the day of the booking + dueDaysAfterFreezing instead, "
                + "opened or not. "
                + "NEVER_EXPIRES for a product without due date.")
        @Nullable LocalDate dueDate,
        @Schema(description = "Proposal: by the chill rule of the product.") @Nullable LocalDate chillFrom,
        @Schema(description = "What the entered amount cost, not the price of one unit. It goes into the price "
                + "history (not for a dish, nor if the price per stock unit "
                + "is too small or large to be stored). Without one the preview has a priceProposal; the "
                + "booking takes no price by itself.")
        @Nullable @PositiveOrZero @Price BigDecimal price,
        @Nullable Long storeId,
        @Schema(description = StockApi.NAME_RULE + "storeId.")
        @Nullable @Size(max = NamedRecord.NAME_MAX_LENGTH) @StorableText String storeName,
        @Schema(description = "Proposal: the day of the booking. Never in the future (DATE_IN_FUTURE).")
        @Nullable LocalDate purchasedOn,
        @Schema(description = "Absent: false. Opened on the purchase date, without one on the day of the booking.")
        @Nullable Boolean opened,
        @Schema(description = "Proposal: the container type of the product.") @Nullable Long containerTypeId,
        @Schema(description = "In grams. Proposal: the tare of the container type, else that of the product.")
        @Nullable @PositiveOrZero @Amount BigDecimal tareWeight,
        @Schema(description = StockApi.LEAVE_EMPTY + "None that is given " + StockApi.NOT_TO_LEAVE_EMPTY + " Nothing "
                + "is proposed from what is empty: no due date without PURCHASED_ON, no day to chill from that counts "
                + "from an empty date, no tare without CONTAINER_TYPE.")
        @Nullable List<@NotNull EmptyField> leaveEmpty,
        @Nullable @Size(max = StockEntry.NOTE_MAX_LENGTH) @StorableText String note,
        @Schema(description = StockApi.FREEZER_RULE) @Nullable Boolean confirmNotFreezable) implements LineOfRecords {

    static final int UNIT_MAX_LENGTH = 100;
}
