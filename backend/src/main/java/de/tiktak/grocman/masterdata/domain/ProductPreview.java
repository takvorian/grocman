package de.tiktak.grocman.masterdata.domain;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * What a product would be that is not created (W05.4).
 *
 * @param units in which its amounts could be entered, without a package ({@link EnterableUnits})
 * @param barcodes likewise for the package of each of its barcodes, in the order of the request
 * @param initialStock {@code null}: the request has none
 */
public record ProductPreview(List<UnitSummary> units, List<PackageUnits> barcodes,
        @Nullable InitialStockPreview initialStock) {

    /** The units an amount could be entered in that is of the package of a barcode. */
    public record PackageUnits(String barcode, List<UnitSummary> units) {
    }
}
