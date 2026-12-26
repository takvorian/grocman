package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.validation.Amount;
import de.tiktak.grocman.common.validation.Price;
import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.masterdata.domain.ProductPrice;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.jspecify.annotations.Nullable;

/** Body of {@code POST /api/v1/products/{productId}/prices} (FM-PR-3, W04.9). */
public record ProductPriceCreateRequest(
        @Schema(description = "The day the price was seen, not after today in the time zone of the installation.")
        @NotNull LocalDate date,
        @Schema(description = "Where; absent: unknown.") @Nullable Long storeId,
        @Schema(description = ProductPriceCreateRequest.PACK_PRICE_RULE)
        @NotNull @PositiveOrZero @Price BigDecimal packPrice,
        @Schema(description = "What the price is for, in packUnitId; 1 for a price per unit.")
        @NotNull @Positive @Amount BigDecimal packAmount,
        @NotNull Long packUnitId,
        @Schema(description = ProductPriceCreateRequest.BARCODE_RULE) @Nullable Long productBarcodeId,
        @Schema(description = "A special offer; absent: no.") @Nullable Boolean discounted,
        @Nullable @Size(max = ProductPrice.NOTE_MAX_LENGTH) @StorableText String note) {

    static final String PACK_PRICE_RULE = "The price of packAmount in the currency of the installation, without "
            + "deposit.";
    static final String BARCODE_RULE = "Id of a barcode of the product, the package the price is for: its content "
            + "counts when packUnitId is converted into the stock unit.";
}
