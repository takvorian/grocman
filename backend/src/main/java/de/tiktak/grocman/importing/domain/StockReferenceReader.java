package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.importing.domain.StockReferences.KnownProduct;
import de.tiktak.grocman.importing.domain.StockReferences.Place;
import de.tiktak.grocman.importing.domain.StockReferences.StockedProduct;
import de.tiktak.grocman.masterdata.domain.LocationDraft;
import de.tiktak.grocman.masterdata.domain.LocationType;
import de.tiktak.grocman.masterdata.domain.ProductDraft;
import de.tiktak.grocman.masterdata.domain.ProductSync;
import de.tiktak.grocman.masterdata.domain.StoredProduct;
import de.tiktak.grocman.masterdata.domain.UnitService;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Finds what the stock of Grocy refers to, with a fixed number of statements. */
@Component
class StockReferenceReader {

    private static final String STOCK_UNIT = "qu_id_stock";

    private final ImportMappings mappings;
    private final ProductSync products;
    private final UnitService units;
    private final LocationAdapter locations;
    private final StoreAdapter stores;

    StockReferenceReader(ImportMappings mappings, ProductSync products, UnitService units, LocationAdapter locations,
            StoreAdapter stores) {
        this.mappings = mappings;
        this.products = products;
        this.units = units;
        this.locations = locations;
        this.stores = stores;
    }

    /** The products of GrocMan that these ones of Grocy became. */
    Set<Long> productIds(Collection<Long> numbers) {
        KnownOrigins known = origins(ImportEntity.PRODUCT);
        return numbers.stream().map(known::idOf).filter(Objects::nonNull).collect(Collectors.toSet());
    }

    /**
     * What the stages of this preview plan, or else what is saved: a run goes by what has really become of the
     * products, because the rules can refuse what was planned.
     *
     * @param rows the products of Grocy
     */
    StockReferences read(StageContext context, List<GrocyRow> rows) {
        ImportedProducts planned = context.handover().isPreview() ? context.handover().products() : null;
        return planned == null ? saved(rows) : planned(planned.plan(), context.handover().basics(), rows);
    }

    private KnownOrigins origins(ImportEntity entity) {
        return mappings.of(ImportSource.GROCY, entity);
    }

    private static Map<Long, String> names(List<GrocyRow> rows) {
        return rows.stream().collect(Collectors.toMap(GrocyRow::id,
                row -> UniqueNames.displayName(Objects.requireNonNullElse(row.text("name"), ""))));
    }

    // --- Saved ------------------------------------------------------------------------------------------------------

    private StockReferences saved(List<GrocyRow> rows) {
        Map<Long, StoredProduct> stored = products.findAll().stream()
                .collect(Collectors.toMap(StoredProduct::id, Function.identity()));
        Map<Long, String> unitNames = new UnitAdapter(units).stored().stream()
                .collect(Collectors.toMap(StoredRecord::id, StoredRecord::name));
        KnownOrigins knownProducts = origins(ImportEntity.PRODUCT);
        KnownOrigins knownUnits = origins(ImportEntity.UNIT);
        Map<Long, StockedProduct> found = new HashMap<>();
        for (GrocyRow row : rows) {
            StoredProduct product = stored.get(knownProducts.idOf(row.id()));
            if (product != null) {
                long unit = row.reference(STOCK_UNIT).orElse(0);
                Long unitId = knownUnits.idOf(unit);
                found.put(row.id(), stocked(product.id(), product.draft(), unitId != null
                        && unitNames.containsKey(unitId) ? unitId : null, unit, unitNames::get));
            }
        }
        Map<Long, Place> places = places();
        return new StockReferences(found, knownProducts(id -> {
            StoredProduct product = stored.get(id);
            return product == null ? null : product.draft().name();
        }), names(rows), known(ImportEntity.LOCATION, places.keySet()), places,
                known(ImportEntity.STORE, stores.stored().stream().map(StoredRecord::id).collect(Collectors.toSet())));
    }

    /** @param nameOf what a product of GrocMan is called after the import; {@code null}: it was deleted */
    private Map<Long, KnownProduct> knownProducts(Function<Long, @Nullable String> nameOf) {
        Map<Long, KnownProduct> known = new HashMap<>();
        origins(ImportEntity.PRODUCT).internalIds().forEach((number, id) -> {
            String name = nameOf.apply(id);
            if (name != null) {
                known.put(Long.valueOf(number), new KnownProduct(id, name));
            }
        });
        return known;
    }

    private static StockedProduct stocked(long id, ProductDraft product, @Nullable Long unitId, long unit,
            Function<Long, String> unitNames) {
        long stockUnitId = Objects.requireNonNull(product.links().stockUnitId(), "required (FM-P-1)");
        return new StockedProduct(id, product.name(), unitId, unitId == null ? Long.toString(unit)
                : unitNames.apply(unitId), stockUnitId, unitNames.apply(stockUnitId),
                product.links().defaultLocationId(), product.shelfLife().neverExpires(),
                product.behaviour().freezable(), product.behaviour().stockTracked());
    }

    /** The records Grocy's are, as far as they are still there. */
    private Map<Long, Long> known(ImportEntity entity, Set<Long> existing) {
        return origins(entity).internalIds().entrySet().stream().filter(known -> existing.contains(known.getValue()))
                .collect(Collectors.toMap(known -> Long.valueOf(known.getKey()), Map.Entry::getValue));
    }

    private Map<Long, Place> places() {
        return locations.stored().stream().map(stored -> new Place(stored.id(), stored.key(), stored.name(),
                stored.draft().active(), stored.draft().type() == LocationType.FREEZER))
                .collect(Collectors.toMap(Place::id, Function.identity()));
    }

    // --- Planned ----------------------------------------------------------------------------------------------------

    private StockReferences planned(ProductPlan plan, ImportedBasics basics, List<GrocyRow> rows) {
        Map<Long, StockedProduct> found = new HashMap<>();
        for (GrocyRow row : rows) {
            ProductPlan.Planned product = plan.planned(row.id());
            if (product != null) {
                long unit = row.reference(STOCK_UNIT).orElse(0);
                RecordTarget<?> unitTarget = basics.units().target(unit);
                found.put(row.id(), stocked(product.id(), product.draft(),
                        unitTarget == null ? null : Long.valueOf(unitTarget.id()), unit, basics.units()::nameOf));
            }
        }
        Map<Long, Place> places = places();
        basics.locations().targets().values().forEach(target -> places.put(target.id(), planned(target)));
        return new StockReferences(found, knownProducts(plan::nameOf), names(rows), ids(basics.locations()), places,
                ids(basics.stores()));
    }

    private static Place planned(RecordTarget<LocationDraft> target) {
        StoredRecord<LocationDraft> stored = target.stored();
        return new Place(target.id(), UniqueNames.comparisonKey(target.name()), target.name(), target.isActive(),
                stored == null ? LocationAdapter.isFreezer(target.leader())
                        : stored.draft().type() == LocationType.FREEZER);
    }

    private static Map<Long, Long> ids(NamedRecordPlan<?> plan) {
        Map<Long, Long> ids = new HashMap<>();
        plan.targets().forEach((number, target) -> ids.put(number, target.id()));
        return ids;
    }
}
