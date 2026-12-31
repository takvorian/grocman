package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.masterdata.domain.LocationDraft;
import de.tiktak.grocman.masterdata.domain.ProductGroupDraft;
import de.tiktak.grocman.masterdata.domain.StoreDraft;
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
    public StageData read(GrocyClient grocy, StageReport report, StageHandover handover) {
        GrocyRecord.Table unitRows = records(grocy, "quantity_units", ImportEntity.UNIT, report);
        List<GrocyConversion> conversionRows = GrocyConversion.read(grocy.rows("quantity_unit_conversions"));
        GrocyRecord.Table locationRows = records(grocy, "locations", ImportEntity.LOCATION, report);
        GrocyRecord.Table storeRows = records(grocy, "shopping_locations", ImportEntity.STORE, report);
        GrocyRecord.Table groupRows = records(grocy, "product_groups", ImportEntity.PRODUCT_GROUP, report);
        return context -> {
            NamedRecordPlan<UnitDraft> unitPlan = new NamedRecordPlan<>(new UnitAdapter(units), mappings,
                    context);
            List<PlannedChange> changes = new ArrayList<>(unitPlan.plan(unitRows));
            ConversionPlan conversionPlan = ConversionPlan.global(conversions, mappings, unitPlan, context);
            changes.addAll(conversionPlan.plan(conversionRows));
            conversionPlan.sayGone(conversionRows);
            NamedRecordPlan<LocationDraft> locationPlan = new NamedRecordPlan<>(locations, mappings, context);
            changes.addAll(locationPlan.plan(locationRows));
            NamedRecordPlan<StoreDraft> storePlan = new NamedRecordPlan<>(stores, mappings, context);
            changes.addAll(storePlan.plan(storeRows));
            NamedRecordPlan<ProductGroupDraft> groupPlan = new NamedRecordPlan<>(groups, mappings, context);
            changes.addAll(groupPlan.plan(groupRows));
            context.handover().leave(new ImportedBasics(unitPlan, conversionPlan, locationPlan, storePlan,
                    groupPlan));
            return changes;
        };
    }

    private static GrocyRecord.Table records(GrocyClient grocy, String table, ImportEntity entity,
            StageReport report) {
        return GrocyRecord.read(entity, grocy.rows(table), report);
    }
}
