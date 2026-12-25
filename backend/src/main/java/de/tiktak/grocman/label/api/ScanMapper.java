package de.tiktak.grocman.label.api;

import de.tiktak.grocman.label.domain.ScannedCode;
import de.tiktak.grocman.masterdata.domain.BarcodeView;
import de.tiktak.grocman.masterdata.domain.ScannedProduct;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Maps resolved scans. */
@Component
public class ScanMapper {

    public ScanResponse toResponse(ScannedCode scanned) {
        return new ScanResponse(toResponse(scanned.product()),
                scanned.barcode() == null ? null : toResponse(scanned.barcode()));
    }

    private static ScanProductResponse toResponse(ScannedProduct product) {
        return new ScanProductResponse(product.id(), product.name(), product.active(), product.stockTracked(),
                product.pictureFileId(), toResponse(product.stockUnit()), toResponse(product.purchaseUnit()),
                toResponse(product.consumeUnit()));
    }

    private static ScanPackageResponse toResponse(BarcodeView barcode) {
        return new ScanPackageResponse(barcode.id(), barcode.barcode(), barcode.amount(), toResponse(barcode.unit()),
                barcode.lastPrice());
    }

    private static @Nullable ScanUnitResponse toResponse(@Nullable UnitSummary unit) {
        return unit == null ? null : new ScanUnitResponse(unit.id(), unit.name(), unit.namePlural(),
                unit.abbreviation(), unit.decimals());
    }
}
