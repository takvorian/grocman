package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.setting.domain.SettingsService;
import de.tiktak.grocman.stock.domain.StockSync;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * The present stock (FM-IMP-3), after all master data: what is in stock refers to products, locations and stores of
 * this run or an earlier one.
 */
@Component
@Order(StockStage.POSITION)
class StockStage implements ImportStage {

    /** Leaves room for further stages of master data before it; the pictures come after it. */
    static final int POSITION = 50;

    private final StockSync stock;
    private final StockReferenceReader references;
    private final ImportMappings mappings;
    private final SettingsService settings;

    StockStage(StockSync stock, StockReferenceReader references, ImportMappings mappings, SettingsService settings) {
        this.stock = stock;
        this.references = references;
        this.mappings = mappings;
        this.settings = settings;
    }

    @Override
    public ImportStageKey key() {
        return ImportStageKey.STOCK;
    }

    @Override
    public ImportScope scope() {
        return ImportScope.STOCK;
    }

    @Override
    public List<ImportEntity> entities() {
        return List.of(ImportEntity.STOCK_ENTRY);
    }

    @Override
    public StageData read(GrocyClient grocy, StageReport report, StageHandover handover) {
        List<GrocyStockRow> rows = GrocyStockRow.read(handover.rows(grocy, "stock"));
        List<GrocyRow> products = handover.rows(grocy, "products");
        report.read(ImportEntity.STOCK_ENTRY, rows.size());
        return context -> {
            KnownOrigins known = mappings.of(ImportSource.GROCY, ImportEntity.STOCK_ENTRY);
            if (!context.handover().isPreview()) { // before anything is read that is decided on
                stock.lock(references.productIds(rows.stream().map(GrocyStockRow::product)
                        .collect(Collectors.toSet())), known.internalIds().values());
            }
            return new StockPlan(stock, known, context, references.read(context, products),
                    settings.currency().getCurrencyCode()).plan(rows);
        };
    }
}
