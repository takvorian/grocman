package de.tiktak.grocman.label.api;

import de.tiktak.grocman.common.api.UnitRef;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * The package with the scanned barcode (FM-P-4).
 *
 * @param barcode the code as stored; may differ from the scanned one in case and leading zeros
 * @param amount content of the package in {@code unit}; both absent when unknown
 * @param lastPrice last price of the package (FM-PR-5)
 */
public record ScanPackageResponse(Long barcodeId, String barcode, @Nullable BigDecimal amount,
        @Nullable UnitRef unit, @Nullable BigDecimal lastPrice) {
}
