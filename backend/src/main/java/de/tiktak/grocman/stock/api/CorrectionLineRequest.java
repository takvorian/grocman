package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.validation.Amount;
import de.tiktak.grocman.common.validation.Price;
import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.masterdata.domain.NamedRecord;
import de.tiktak.grocman.stock.domain.EmptyField;
import de.tiktak.grocman.stock.domain.StockEntry;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A line of a correction (FM-BK-16): either an entry that is set right ({@code stockEntryId}) or stock that was found
 * ({@code productId} or {@code productName}). A property of the other kind is refused with {@code NOT_APPLICABLE}.
 */
@RecordsGivenOnce
public record CorrectionLineRequest(
        @Schema(description = "The entry to set right; absent for stock that was found.") @Nullable Long stockEntryId,
        @Schema(description = "Required with stockEntryId: the version of the entry the user has seen. Another one is "
                + "409 CONCURRENT_MODIFICATION, so an outdated or repeated correction never counts twice.")
        @Nullable Long version,
        @Schema(description = "The product of stock that was found: the line creates an entry. Its proposals are those "
                + "of a purchase.")
        @Nullable Long productId,
        @Schema(description = "Like the other names only for stock that was found. " + StockApi.NAME_RULE
                + "productId.")
        @Nullable @Size(max = NamedRecord.NAME_MAX_LENGTH) @StorableText String productName,
        @Schema(description = "What is there, not the difference, without the container. With stockEntryId absent "
                + "means unchanged, and 0 closes the entry; stock that was found has more than 0.")
        @Nullable @PositiveOrZero @Amount BigDecimal amount,
        @Schema(description = "Id (digits only) or abbreviation. Required beside amount with stockEntryId; for stock "
                + "that was found the proposal is the purchase unit of the product, else its stock unit.")
        @Nullable @Size(max = PurchaseLineRequest.UNIT_MAX_LENGTH) String unit,
        @Schema(description = StockApi.NAME_RULE + "unit; the name or the abbreviation of a unit.")
        @Nullable @Size(max = NamedRecord.NAME_MAX_LENGTH) @StorableText String unitName,
        @Schema(description = "With stockEntryId absent means unchanged; for stock that was found the proposal "
                + "is that of a purchase. NEVER_EXPIRES for a product without due date.")
        @Nullable LocalDate dueDate,
        @Schema(description = "Only with stockEntryId. true: the entry has no due date.")
        @Nullable Boolean clearDueDate,
        @Schema(description = "With stockEntryId absent means unchanged, unless the due date changes and "
                + "the product is chilled some days before it: then it follows.")
        @Nullable LocalDate chillFrom,
        @Schema(description = "Only with stockEntryId. true: the entry has no day to chill from.")
        @Nullable Boolean clearChillFrom,
        @Schema(description = "Only with productId, as the following ones. A barcode of the product: its package "
                + "counts for the conversion of the amount.")
        @Nullable Long productBarcodeId,
        @Schema(description = "Proposal: the default location of the product.") @Nullable Long locationId,
        @Schema(description = StockApi.NAME_RULE + "locationId.")
        @Nullable @Size(max = NamedRecord.NAME_MAX_LENGTH) @StorableText String locationName,
        @Schema(description = "Absent: fresh.") @Nullable Long stateId,
        @Schema(description = "What the entered amount is worth, not the price of one unit. It makes no entry in the "
                + "price history.")
        @Nullable @PositiveOrZero @Price BigDecimal price,
        @Nullable Long storeId,
        @Schema(description = StockApi.NAME_RULE + "storeId.")
        @Nullable @Size(max = NamedRecord.NAME_MAX_LENGTH) @StorableText String storeName,
        @Schema(description = "Proposal: the day of the booking. Never in the future (DATE_IN_FUTURE).")
        @Nullable LocalDate purchasedOn,
        @Schema(description = "Absent: false.") @Nullable Boolean opened,
        @Schema(description = "Proposal: the container type of the product.") @Nullable Long containerTypeId,
        @Schema(description = "In grams. Proposal: the tare of the container type, else that of the product.")
        @Nullable @PositiveOrZero @Amount BigDecimal tareWeight,
        @Schema(description = StockApi.LEAVE_EMPTY + "Only stock that was found; an entry that is set right "
                + "has clearDueDate and clearChillFrom. None that is given " + StockApi.NOT_TO_LEAVE_EMPTY + " Nothing "
                + "is proposed from what is empty: no due date without PURCHASED_ON, no day to chill from that counts "
                + "from an empty date, no tare without CONTAINER_TYPE.")
        @Nullable List<@NotNull EmptyField> leaveEmpty,
        @Schema(description = "Note of the new entry.")
        @Nullable @Size(max = StockEntry.NOTE_MAX_LENGTH) @StorableText String note,
        @Schema(description = StockApi.FREEZER_RULE) @Nullable Boolean confirmNotFreezable) implements LineOfRecords {

    /** Stock that was found, not an entry that is set right. */
    boolean isFound() {
        return stockEntryId == null && (productId != null || productName != null);
    }
}
