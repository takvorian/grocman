package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.common.api.UnitRef;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * A barcode of a product (FM-P-4, W04.4).
 *
 * @param barcode the code without white space
 * @param amount content of the package in {@code unit}; both absent when unknown
 * @param store where the package is sold
 * @param lastPrice last price of the package (FM-PR-5)
 */
public record BarcodeResponse(Long id, Long version, String barcode, @Nullable BigDecimal amount,
        @Nullable UnitRef unit, @Nullable Ref store, @Nullable BigDecimal lastPrice, @Nullable String note) {
}
