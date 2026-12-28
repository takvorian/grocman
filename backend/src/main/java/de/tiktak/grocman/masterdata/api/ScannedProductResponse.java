package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.ProductStockResponse;
import de.tiktak.grocman.common.api.UnitRef;
import io.swagger.v3.oas.annotations.media.Schema;
import org.jspecify.annotations.Nullable;

/**
 * The product behind a scanned code, with what a scan dialog needs of it (A00.10, A01.4).
 *
 * @param active {@code false}: found, but not offered for selection (FM-P-8)
 * @param stockTracked {@code false}: no stock is kept, nothing can be booked (FM-P-3)
 * @param purchaseUnit absent: bought in the stock unit
 * @param consumeUnit absent: consumed in the stock unit
 */
public record ScannedProductResponse(Long id, String name, Boolean active, Boolean stockTracked,
        @Nullable Long pictureFileId, UnitRef stockUnit, @Nullable UnitRef purchaseUnit,
        @Nullable UnitRef consumeUnit,
        @Schema(description = "What is in stock of the product; the amount 0 when there is nothing. Absent: the user "
                + "has no STOCK_READ.")
        @Nullable ProductStockResponse stock) {
}
