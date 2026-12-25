package de.tiktak.grocman.label.domain;

import de.tiktak.grocman.masterdata.domain.BarcodeView;
import de.tiktak.grocman.masterdata.domain.ScannedProduct;
import org.jspecify.annotations.Nullable;

/**
 * What a scanned code stands for (FM-QR-2).
 *
 * @param barcode the barcode with the content of its package; {@code null} for a label, which names no package
 */
public record ScannedCode(ScannedProduct product, @Nullable BarcodeView barcode) {
}
