package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.masterdata.domain.ProductPictureService;
import de.tiktak.grocman.masterdata.domain.ProductService;
import de.tiktak.grocman.masterdata.domain.ProductSync;
import java.util.List;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The pictures of the products (FM-IMP-3, FM-P-9). It comes last because it takes longest, and it is the one stage that
 * saves every record by itself ({@link ImportStageKey#isSavingEachRecord}).
 */
@Component
@Order(PicturesStage.LAST)
class PicturesStage implements ImportStage {

    static final int LAST = 100;

    private final ProductSync products;
    private final ImportMappings mappings;
    private final PictureTransfer.Services services;

    PicturesStage(ProductSync products, ProductPictureService pictures, ProductService productService,
            ImportMappings mappings, PlatformTransactionManager transactions) {
        this.products = products;
        this.mappings = mappings;
        TransactionTemplate transaction = new TransactionTemplate(transactions);
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        this.services = new PictureTransfer.Services(pictures, productService, products, mappings, transaction);
    }

    @Override
    public ImportStageKey key() {
        return ImportStageKey.PICTURES;
    }

    @Override
    public ImportScope scope() {
        return ImportScope.PICTURES;
    }

    @Override
    public List<ImportEntity> entities() {
        return List.of(ImportEntity.PICTURE);
    }

    @Override
    public StageData read(GrocyClient grocy, StageReport report, StageHandover handover) {
        List<GrocyRow> rows = handover.rows(grocy, "products");
        PictureTransfer transfer = new PictureTransfer(grocy, services);
        return context -> new PicturePlan(products, mappings, context, transfer).plan(rows);
    }
}
