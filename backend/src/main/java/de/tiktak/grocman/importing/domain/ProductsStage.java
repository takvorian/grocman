package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.masterdata.domain.ProductSync;
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.UnitConversionService;
import de.tiktak.grocman.masterdata.domain.UnitService;
import de.tiktak.grocman.masterdata.domain.UnitView;
import de.tiktak.grocman.stock.domain.StockSync;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * The second stage (FM-IMP-2): the products and their conversions, saved together with the first change
 * ({@link ProductSync#save}): a new stock unit is converted with the new conversions (FM-U-6), and a product GrocMan
 * refuses keeps the ones it has: if that turns out only after they were saved, the stage is done again without them.
 */
@Component
@Order(2)
class ProductsStage implements ImportStage {

    private final ProductSync products;
    private final UnitConversionService conversions;
    private final UnitService units;
    private final ImportMappings mappings;
    private final StockSync stock;

    ProductsStage(ProductSync products, UnitConversionService conversions, UnitService units,
            ImportMappings mappings, StockSync stock) {
        this.products = products;
        this.stock = stock;
        this.conversions = conversions;
        this.units = units;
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
        Map<Long, List<FieldViolation>> refused = new HashMap<>(); // found out by an attempt that was taken back
        return context -> {
            ProductPlan plan = new ProductPlan(products, mappings, context, table);
            ProductConversions planned = new ProductConversions(conversions, mappings, context, plan);
            planned.plan(rows);
            plan.plan(table, energyInKilojoules, new TareWeights(planned, units.findShipped(ShippedUnit.GRAM)
                    .map(UnitView::id).orElse(null), context),
                    new DatedStock(dated, stock.findProductsWithDueDate()));
            planned.sayWithoutWay();
            context.handover().leave(plan);
            context.handover().leave(planned);
            Runnable save = once(() -> {
                products.lock(plan.versionsToLock(planned.toSave()));
                try {
                    plan.save(planned.toSave(), refused);
                } catch (ProductSync.RefusedAfterConversions known) {
                    refused.putAll(known.refusals());
                    throw new StageRepetition(known);
                }
            });
            List<PlannedChange> changes = new ArrayList<>(plan.changes());
            changes.addAll(planned.changes());
            return changes.stream().map(change -> new PlannedChange(change.entity(), change.outcome(), () -> {
                save.run();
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
