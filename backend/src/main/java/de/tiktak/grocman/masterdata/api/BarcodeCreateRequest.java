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
 * Body of {@code POST /api/v1/products/{productId}/barcodes} (FM-P-4, W04.4, W05.3), also in {@code barcodes} of a new
 * product.
 *
 * @param amount content of the package, together with {@code unitId}; absent: unknown
 * @param storeId where the package is sold
 * @param lastPrice last price of the package, in the currency of the installation (FM-PR-5); a purchase of this day or
 *     later that is recorded afterwards replaces it, and it comes back when that purchase is reversed
 */
public record BarcodeCreateRequest(
        @Schema(description = BarcodeCreateRequest.CODE_RULE) @NotNull String barcode,
        @Nullable @Positive @Amount BigDecimal amount, @Nullable Long unitId, @Nullable Long storeId,
        @Nullable @PositiveOrZero @Price BigDecimal lastPrice,
        @Nullable @Size(max = ProductBarcode.NOTE_MAX_LENGTH) @StorableText String note) {

    /** What a code may be and when two are the same. */
    static final String CODE_RULE = "1 to 64 characters of printable ASCII with at least one letter or digit, without "
            + "/ \\ ; %; white space is removed. Check digits are not verified. Two codes are the same ignoring case; "
            + "numbers of 12 to 14 digits are compared as GTIN, so a UPC-A code and the same code with a leading zero "
            + "are one.";
}
