package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.masterdata.domain.LocationDraft;
import de.tiktak.grocman.masterdata.domain.UnitConversionService;
import de.tiktak.grocman.masterdata.domain.UnitDraft;
import de.tiktak.grocman.masterdata.domain.UnitService;
import java.util.ArrayList;
import java.util.List;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/** The first stage (FM-IMP-2): what products and stock refer to later. */
@Component
@Order(1)
class BasicMasterDataStage implements ImportStage {

    private final UnitService units;
    private final UnitConversionService conversions;
    private final LocationAdapter locations;
    private final StoreAdapter stores;
    private final ProductGroupAdapter groups;
    private final ImportMappings mappings;

    BasicMasterDataStage(UnitService units, UnitConversionService conversions, LocationAdapter locations,
            StoreAdapter stores, ProductGroupAdapter groups, ImportMappings mappings) {
        this.units = units;
        this.conversions = conversions;
        this.locations = locations;
        this.stores = stores;
        this.groups = groups;
        this.mappings = mappings;
    }

    @Override
    public ImportStageKey key() {
        return ImportStageKey.BASIC_MASTER_DATA;
    }

    @Override
    public ImportScope scope() {
        return ImportScope.MASTER_DATA;
    }

    @Override
    public List<ImportEntity> entities() {
        return List.of(ImportEntity.UNIT, ImportEntity.UNIT_CONVERSION, ImportEntity.LOCATION, ImportEntity.STORE,
                ImportEntity.PRODUCT_GROUP);
    }

    @Override
    public StageData read(GrocyClient grocy, StageReport report) {
        List<GrocyRecord> unitRows = records(grocy, "quantity_units", ImportEntity.UNIT, report);
        List<GrocyConversion> conversionRows = GrocyConversion.read(grocy.rows("quantity_unit_conversions"));
        List<GrocyRecord> locationRows = records(grocy, "locations", ImportEntity.LOCATION, report);
        List<GrocyRecord> storeRows = records(grocy, "shopping_locations", ImportEntity.STORE, report);
        List<GrocyRecord> groupRows = records(grocy, "product_groups", ImportEntity.PRODUCT_GROUP, report);
        return context -> {
            NamedRecordPlan<UnitDraft> unitPlan = new NamedRecordPlan<>(new UnitAdapter(units, conversionRows),
                    mappings, context);
            List<PlannedChange> changes = new ArrayList<>(unitPlan.plan(unitRows));
            changes.addAll(new ConversionPlan(conversions, mappings, unitPlan.targets(), context)
                    .plan(conversionRows));
            changes.addAll(new NamedRecordPlan<LocationDraft>(locations, mappings, context).plan(locationRows));
            changes.addAll(new NamedRecordPlan<>(stores, mappings, context).plan(storeRows));
            changes.addAll(new NamedRecordPlan<>(groups, mappings, context).plan(groupRows));
            return changes;
        };
    }

    private static List<GrocyRecord> records(GrocyClient grocy, String table, ImportEntity entity,
            StageReport report) {
        return GrocyRecord.read(entity, grocy.rows(table), report);
    }
}
