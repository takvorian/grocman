package de.tiktak.grocman.stock.domain;

import org.jspecify.annotations.Nullable;

/** A product and the barcode that used-up entries of it were bought with; {@code null}: with none. */
public record ClosedPackage(Long productId, @Nullable Long barcodeId) {
}
