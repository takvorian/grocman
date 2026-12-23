package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * A barcode as read after the transaction (FM-P-4, W04.4).
 *
 * @param amount content of the package, {@code null} together with {@code unit}
 */
public record BarcodeView(long id, long version, String barcode, @Nullable BigDecimal amount,
        @Nullable UnitSummary unit, @Nullable RecordRef store, @Nullable BigDecimal lastPrice, @Nullable String note) {

    static BarcodeView of(ProductBarcode barcode) {
        Unit unit = barcode.getUnit();
        Store store = barcode.getStore();
        return new BarcodeView(barcode.getId(), barcode.getVersion(), barcode.getBarcode(), barcode.getAmount(),
                unit == null ? null : UnitSummary.of(unit), store == null ? null : RecordRef.of(store),
                barcode.getLastPrice(), barcode.getNote());
    }
}
