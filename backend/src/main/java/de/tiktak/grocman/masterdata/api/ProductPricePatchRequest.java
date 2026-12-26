package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.Patch;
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

/**
 * Body of {@code PATCH /api/v1/products/{productId}/prices/{id}} (FM-PR-3, FM-PR-4): absent properties stay unchanged,
 * {@code null} clears.
 *
 * @param version the version read, or header {@code If-Match} (API-C-6)
 */
public record ProductPricePatchRequest(
        Patch<@NotNull LocalDate> date, Patch<Long> storeId,
        @Schema(description = ProductPriceCreateRequest.PACK_PRICE_RULE)
        Patch<@NotNull @PositiveOrZero @Price BigDecimal> packPrice,
        Patch<@NotNull @Positive @Amount BigDecimal> packAmount, Patch<@NotNull Long> packUnitId,
        @Schema(description = ProductPriceCreateRequest.BARCODE_RULE) Patch<Long> productBarcodeId,
        Patch<@NotNull Boolean> discounted,
        Patch<@Size(max = ProductPrice.NOTE_MAX_LENGTH) @StorableText String> note,
        @Schema(description = "An outlier: shown, but it counts neither for key figures nor as last price. The only "
                + "property that changes for every source.")
        Patch<@NotNull Boolean> excluded,
        @Nullable Long version) {
}
