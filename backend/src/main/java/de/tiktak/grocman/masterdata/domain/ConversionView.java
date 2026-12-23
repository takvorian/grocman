package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * A conversion as read after the transaction (W07.2, W07.3): 1 {@code fromUnit} = {@code factor} × {@code toUnit},
 * valid in both directions (FM-U-2).
 *
 * @param product the product the conversion belongs to, also through its barcode; {@code null} when global
 * @param barcode the barcode of a conversion of scope {@link ConversionScope#BARCODE}, named by its code
 * @param factor with {@value UnitConversion#FACTOR_SCALE} decimal places, as stored
 */
public record ConversionView(long id, long version, ConversionScope scope, @Nullable RecordRef product,
        @Nullable RecordRef barcode, UnitSummary fromUnit, UnitSummary toUnit, BigDecimal factor,
        @Nullable String note) {

    static ConversionView of(UnitConversion conversion) {
        ProductBarcode barcode = conversion.getProductBarcode();
        Product product = barcode == null ? conversion.getProduct() : barcode.getProduct();
        return new ConversionView(conversion.getId(), conversion.getVersion(), conversion.getScopeType(),
                product == null ? null : RecordRef.of(product),
                barcode == null ? null : new RecordRef(barcode.getId(), barcode.getBarcode()),
                UnitSummary.of(conversion.getFromUnit()), UnitSummary.of(conversion.getToUnit()),
                conversion.getFactor(), conversion.getNote().orElse(null));
    }
}
