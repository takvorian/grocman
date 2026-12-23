package de.tiktak.grocman.masterdata.domain;

import org.jspecify.annotations.Nullable;

/**
 * Filters of the conversion list (W07.2, W07.3); {@code null} means "any".
 *
 * @param unitId only conversions with this unit on either side
 * @param productId only conversions of this product and of its barcodes (W04.3), not those it inherits
 * @param barcodeId only conversions of this barcode
 */
public record ConversionFilter(@Nullable Long unitId, @Nullable ConversionScope scope, @Nullable Long productId,
        @Nullable Long barcodeId) {

    /** The conversions of any scope with this unit. */
    static ConversionFilter ofUnit(long unitId) {
        return new ConversionFilter(unitId, null, null, null);
    }
}
