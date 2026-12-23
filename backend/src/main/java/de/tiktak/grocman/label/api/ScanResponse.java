package de.tiktak.grocman.label.api;

import org.jspecify.annotations.Nullable;

/**
 * The answer of {@code GET /api/v1/scan}. Which property is present tells what was scanned; today that is always the
 * product, later it can be a stock entry or a location instead (FM-QR-8), hence optional.
 *
 * @param packageContent the package with the scanned barcode; absent for a label, which names no package (FM-QR-2)
 */
public record ScanResponse(@Nullable ScanProductResponse product, @Nullable ScanPackageResponse packageContent) {
}
