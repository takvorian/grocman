package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.UnitRef;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * The answer of {@code GET /api/v1/barcodes/{code}}: which package this is.
 *
 * @param barcodeId the barcode found
 * @param barcode the code as stored; may differ from the code asked for in case and leading zeros
 * @param amount content of the package in {@code unit}; both absent when unknown
 * @param lastPrice last price of the package (FM-PR-5)
 */
public record BarcodeLookupResponse(Long barcodeId, String barcode, ScannedProductResponse product,
        @Nullable BigDecimal amount, @Nullable UnitRef unit, @Nullable BigDecimal lastPrice) {
}
