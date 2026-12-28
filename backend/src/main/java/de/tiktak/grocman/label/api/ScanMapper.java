package de.tiktak.grocman.label.api;

import de.tiktak.grocman.common.api.ProductStockResponse;
import de.tiktak.grocman.common.api.UnitRef;
import de.tiktak.grocman.label.domain.ScannedCode;
import de.tiktak.grocman.masterdata.domain.BarcodeView;
import de.tiktak.grocman.masterdata.domain.ScannedProduct;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Maps resolved scans. */
@Component
public class ScanMapper {

    public ScanResponse toResponse(ScannedCode scanned, @Nullable ProductStockResponse stock) {
        return new ScanResponse(toResponse(scanned.product(), stock),
                scanned.barcode() == null ? null : toResponse(scanned.barcode()));
    }

    private static ScanProductResponse toResponse(ScannedProduct product,
            @Nullable ProductStockResponse stock) {
        return new ScanProductResponse(product.id(), product.name(), product.active(), product.stockTracked(),
                product.pictureFileId(), toRef(product.stockUnit()), toRef(product.purchaseUnit()),
                toRef(product.consumeUnit()), stock);
    }

    private static ScanPackageResponse toResponse(BarcodeView barcode) {
        return new ScanPackageResponse(barcode.id(), barcode.barcode(), barcode.amount(), toRef(barcode.unit()),
                barcode.lastPrice());
    }

    private static @Nullable UnitRef toRef(@Nullable UnitSummary unit) {
        return unit == null ? null : new UnitRef(unit.id(), unit.name(), unit.namePlural(),
                unit.abbreviation(), unit.decimals(), unit.kind());
    }
}
