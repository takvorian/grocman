package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import org.jspecify.annotations.Nullable;

/**
 * A price of a purchase with everything calculated that its entry keeps.
 *
 * @param barcodePrice what one package of the barcode costs; {@code null}: no barcode, or an unknown package
 */
record PreparedPrice(ObservedPrice observed, StockUnitPrice perStockUnit, @Nullable BigDecimal barcodePrice) {
}
