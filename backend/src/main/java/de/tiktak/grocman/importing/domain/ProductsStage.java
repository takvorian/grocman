package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.masterdata.domain.ProductSync;
import de.tiktak.grocman.masterdata.domain.UnitConversionService;
import de.tiktak.grocman.stock.domain.StockSync;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * The second stage (FM-IMP-2): the products and their conversions. The conversions of products GrocMan has already come
 * before the products, because a new stock unit is converted with them (FM-U-6), those of new products after them.
 */
@Component
@Order(2)
class ProductsStage implements ImportStage {

    private final ProductSync products;
    private final UnitConversionService conversions;
    private final ImportMappings mappings;
    private final StockSync stock;

    ProductsStage(ProductSync products, UnitConversionService conversions, ImportMappings mappings, StockSync stock) {
        this.products = products;
        this.stock = stock;
        this.conversions = conversions;
        this.mappings = mappings;
    }

    @Override
    public ImportStageKey key() {
        return ImportStageKey.PRODUCTS;
    }

    @Override
    public ImportScope scope() {
        return ImportScope.MASTER_DATA;
    }

    @Override
    public List<ImportEntity> entities() {
        return List.of(ImportEntity.PRODUCT, ImportEntity.PRODUCT_CONVERSION);
    }

    @Override
    public StageData read(GrocyClient grocy, StageReport report, StageHandover handover) {
        boolean energyInKilojoules = grocy.measuresEnergyInKilojoules();
        GrocyRecord.Table table = GrocyRecord.readProducts(handover.rows(grocy, "products"), report);
        Map<Long, List<GrocyConversion>> rows = GrocyConversion
                .readOfProducts(grocy.rows("quantity_unit_conversions"));
        Set<Long> dated = GrocyStockRow.productsWithDueDate(handover.rows(grocy, "stock"));
        return context -> {
            ProductPlan plan = new ProductPlan(products, mappings, context, table.records());
            plan.plan(table, energyInKilojoules, new DatedStock(dated, stock.findProductsWithDueDate()));
            context.handover().leave(plan);
            ProductConversions planned = new ProductConversions(conversions, mappings, context, plan);
            planned.plan(rows);
            context.handover().leave(planned);
            Runnable lock = once(() -> products.lock(plan.versionsToLock(planned.changedProducts())));
            List<PlannedChange> changes = new ArrayList<>(planned.ofStoredProducts());
            changes.addAll(plan.changes());
            changes.addAll(planned.ofNewProducts());
            return changes.stream().map(change -> new PlannedChange(change.entity(), change.outcome(), () -> {
                lock.run();
                return change.action().get();
            })).toList();
        };
    }

    private static Runnable once(Runnable action) {
        boolean[] done = {false};
        return () -> {
            if (!done[0]) {
                done[0] = true;
                action.run();
            }
        };
    }
}
