package de.tiktak.grocman.label.api;

import org.jspecify.annotations.Nullable;

/**
 * The product behind a scanned code; the same properties as in the answer of {@code GET /api/v1/barcodes/{code}}.
 *
 * @param active {@code false}: found, but not offered for selection (FM-P-8)
 * @param stockTracked {@code false}: no stock is kept, nothing can be booked (FM-P-3)
 * @param purchaseUnit absent: bought in the stock unit
 * @param consumeUnit absent: consumed in the stock unit
 */
public record ScanProductResponse(Long id, String name, Boolean active, Boolean stockTracked,
        @Nullable Long pictureFileId, ScanUnitResponse stockUnit, @Nullable ScanUnitResponse purchaseUnit,
        @Nullable ScanUnitResponse consumeUnit) {
}
