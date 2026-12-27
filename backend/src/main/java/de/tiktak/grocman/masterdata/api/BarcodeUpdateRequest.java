package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.validation.Amount;
import de.tiktak.grocman.common.validation.Price;
import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.masterdata.domain.ProductBarcode;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code PUT /api/v1/products/{productId}/barcodes/{id}}: replaces every field; an absent one is cleared.
 *
 * @param amount content of the package, together with {@code unitId}; absent: unknown
 * @param storeId where the package is sold
 * @param lastPrice last price of the package, in the currency of the installation (FM-PR-5); a purchase of this day or
 *     later that is recorded afterwards replaces it, and it comes back when that purchase is reversed
 * @param version the version read; alternatively as {@code If-Match} header (API-C-6)
 */
public record BarcodeUpdateRequest(
        @Schema(description = BarcodeCreateRequest.CODE_RULE) @NotNull String barcode,
        @Nullable @Positive @Amount BigDecimal amount, @Nullable Long unitId, @Nullable Long storeId,
        @Nullable @PositiveOrZero @Price BigDecimal lastPrice,
        @Nullable @Size(max = ProductBarcode.NOTE_MAX_LENGTH) @StorableText String note, @Nullable Long version) {
}
