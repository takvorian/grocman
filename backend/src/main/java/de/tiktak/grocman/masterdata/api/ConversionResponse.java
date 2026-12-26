package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.Ref;
import de.tiktak.grocman.common.api.UnitRef;
import de.tiktak.grocman.masterdata.domain.ConversionScope;
import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * A unit conversion (W07.2, W07.3): 1 {@code fromUnit} = {@code factor} × {@code toUnit}, valid in both directions
 * (FM-U-2).
 *
 * @param scope where it applies (FM-U-1)
 * @param product the product it belongs to, for the scopes {@code PRODUCT} and {@code BARCODE}; absent when global
 * @param barcode the barcode it belongs to, for the scope {@code BARCODE}; its name is the code. Such a conversion
 *     follows from the content of the barcode and is changed only there (FM-P-4)
 * @param factor with six decimal places, as stored
 */
public record ConversionResponse(Long id, Long version, ConversionScope scope, @Nullable Ref product,
        @Nullable Ref barcode, UnitRef fromUnit, UnitRef toUnit, BigDecimal factor, @Nullable String note) {
}
