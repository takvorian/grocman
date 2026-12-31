package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.masterdata.domain.BarcodeSync;
import de.tiktak.grocman.masterdata.domain.ProductSync;
import java.util.List;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** The third stage (FM-IMP-3): the barcodes of the products. */
@Component
@Order(3)
class BarcodesStage implements ImportStage {

    private final BarcodeSync barcodes;
    private final ProductSync products;
    private final ImportMappings mappings;

    BarcodesStage(BarcodeSync barcodes, ProductSync products, ImportMappings mappings) {
        this.barcodes = barcodes;
        this.products = products;
        this.mappings = mappings;
    }

    @Override
    public ImportStageKey key() {
        return ImportStageKey.BARCODES;
    }

    @Override
    public ImportScope scope() {
        return ImportScope.MASTER_DATA;
    }

    @Override
    public List<ImportEntity> entities() {
        return List.of(ImportEntity.BARCODE);
    }

    @Override
    public StageData read(GrocyClient grocy, StageReport report, StageHandover handover) {
        List<GrocyRow> rows = grocy.rows("product_barcodes");
        return context -> new BarcodePlan(barcodes, products, mappings, context).plan(rows);
    }
}
