package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.common.validation.Amount;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/** An amount to consume (FM-BK-8): from the entry named, or from the stock of a product, "use first" (FM-S-4). */
public record ConsumptionLineRequest(
        @Schema(description = "The product, when the entries are to be chosen, wherever they are stored: opened ones "
                + "first, then by due date (none last; expired ones are taken without a hint), purchase date (unknown "
                + "last) and id, as many as it takes. Either this or stockEntryId (REQUIRED, INVALID).")
        @Nullable Long productId,
        @Schema(description = "Only with productId: takes from stock in this state. Absent: only from stock "
                + "without a state (fresh).")
        @Nullable Long stateId,
        @Schema(description = "Only with productId: a barcode of the product, whose package counts for the conversion "
                + "of the amount. It does not restrict the choice of the entries.")
        @Nullable Long productBarcodeId,
        @Schema(description = "The entry to take from, and only from it. Its own package counts for the conversion.")
        @Nullable Long stockEntryId,
        @Schema(description = "Together with unit. With stockEntryId both may be absent: the whole entry. With "
                + "productId only a preview may leave it out: it shows what there is.")
        @Nullable @Positive @Amount BigDecimal amount,
        @Schema(description = WithdrawalApi.UNIT_RULE)
        @Nullable @Size(max = PurchaseLineRequest.UNIT_MAX_LENGTH) String unit) {
}
