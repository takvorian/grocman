package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.KeyTag;
import de.tiktak.grocman.key.domain.KeyUsage;
import de.tiktak.grocman.masterdata.persistence.ContainerTypeRepository;
import de.tiktak.grocman.masterdata.persistence.LocationRepository;
import de.tiktak.grocman.masterdata.persistence.ProductGroupRepository;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import de.tiktak.grocman.masterdata.persistence.StoreRepository;
import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Component;

/**
 * Finds the records a product refers to and checks them: they exist, and those chosen anew are active; the parent
 * keeps the hierarchy at one level (FM-P-2); tags are keys for products (FM-K-4). Every violation is reported, not only
 * the first.
 */
@Component
class ProductReferenceFinder {

    static final String PARENT_FIELD = "parentProductId";
    static final String STOCK_UNIT_FIELD = "stockUnitId";
    static final String PURCHASE_UNIT_FIELD = "purchaseUnitId";
    static final String KEYS_FIELD = "keyIds";
    static final String NUTRITION_UNIT_FIELD = "nutrition.refUnitId";

    private final UnitRepository units;
    private final ContainerTypeRepository containerTypes;
    private final LocationRepository locations;
    private final StoreRepository stores;
    private final ProductGroupRepository groups;
    private final ProductRepository products;
    private final BookingKeyService keys;
    private final ProductDefaults defaults;

    ProductReferenceFinder(UnitRepository units, ContainerTypeRepository containerTypes, LocationRepository locations,
            StoreRepository stores, ProductGroupRepository groups, ProductRepository products, BookingKeyService keys,
            ProductDefaults defaults) {
        this.units = units;
        this.containerTypes = containerTypes;
        this.locations = locations;
        this.stores = stores;
        this.groups = groups;
        this.products = products;
        this.keys = keys;
        this.defaults = defaults;
    }

    /**
     * What several products need alike, read once for all of them.
     *
     * @param tags the keys that exist among those the products name, by id
     * @param nutritionUnits the units of a nutrition table that names none
     */
    record Shared(Map<Long, KeyTag> tags, ProductDefaults.NutritionUnits nutritionUnits) {
    }

    Shared shared(Collection<ProductDraft> drafts) {
        Set<Long> keyIds = drafts.stream().flatMap(draft -> draft.keyIds().stream()).collect(Collectors.toSet());
        boolean unitMissing = drafts.stream().map(ProductDraft::nutrition)
                .anyMatch(nutrition -> nutrition != null && nutrition.refUnitId() == null);
        return new Shared(keys.findTags(keyIds).stream().collect(Collectors.toMap(KeyTag::id, Function.identity())),
                unitMissing ? defaults.nutritionUnits() : ProductDefaults.NutritionUnits.NOT_NEEDED);
    }

    /**
     * Loads every record the drafts name with one query per kind of record. {@link #find} then takes them from the
     * persistence context instead of loading them one by one. Called after the products are locked, so that none of
     * them is read before its lock.
     */
    void preload(Collection<ProductDraft> drafts) {
        load(products, drafts, List.of(ProductLinks::parentProductId));
        load(units, drafts, List.of(ProductLinks::stockUnitId, ProductLinks::purchaseUnitId,
                ProductLinks::consumeUnitId));
        load(groups, drafts, List.of(ProductLinks::productGroupId));
        load(containerTypes, drafts, List.of(ProductLinks::defaultContainerTypeId));
        load(locations, drafts, List.of(ProductLinks::defaultLocationId, ProductLinks::consumeLocationId));
        load(stores, drafts, List.of(ProductLinks::defaultStoreId));
        units.findAllById(drafts.stream().map(ProductDraft::nutrition).filter(Objects::nonNull)
                .map(NutritionDraft::refUnitId).filter(Objects::nonNull).collect(Collectors.toSet()));
    }

    private static void load(JpaRepository<?, Long> repository, Collection<ProductDraft> drafts,
            List<Function<ProductLinks, @Nullable Long>> links) {
        Set<Long> ids = drafts.stream().flatMap(draft -> links.stream().map(link -> link.apply(draft.links())))
                .filter(Objects::nonNull).collect(Collectors.toSet());
        repository.findAllById(ids);
    }

    /**
     * The records the draft names; the result is only usable when nothing was added to {@code violations}.
     *
     * @param current the product being changed, {@code null} for a new one
     */
    ProductReferences find(ProductDraft draft, @Nullable Product current, ProductHierarchy hierarchy,
            ProductDefaults.NutritionUnits nutritionUnits, List<FieldViolation> violations) {
        ProductLinks links = draft.links();
        Unit stockUnit = unit(STOCK_UNIT_FIELD, links.stockUnitId(), current, Product::getStockUnit, violations);
        if (links.stockUnitId() == null) {
            violations.add(new FieldViolation(STOCK_UNIT_FIELD, ErrorCodes.FIELD_NOT_NULL)); // FM-P-1
        }
        return new ProductReferences(
                record("productGroupId", links.productGroupId(), groups, NamedRecord::isActive, current,
                        Product::getProductGroup, violations),
                parent(links.parentProductId(), current, hierarchy, violations),
                stockUnit,
                unit(PURCHASE_UNIT_FIELD, links.purchaseUnitId(), current, Product::getPurchaseUnit, violations),
                unit("consumeUnitId", links.consumeUnitId(), current, Product::getConsumeUnit, violations),
                record("defaultContainerTypeId", links.defaultContainerTypeId(), containerTypes,
                        ContainerType::isActive, current, Product::getDefaultContainerType, violations),
                record("defaultLocationId", links.defaultLocationId(), locations, NamedRecord::isActive, current,
                        Product::getDefaultLocation, violations),
                record("consumeLocationId", links.consumeLocationId(), locations, NamedRecord::isActive, current,
                        Product::getConsumeLocation, violations),
                record("defaultStoreId", links.defaultStoreId(), stores, NamedRecord::isActive, current,
                        Product::getDefaultStore, violations),
                nutritionRefUnit(draft.nutrition(), nutritionUnits.forStockUnit(stockUnit), current, violations));
    }

    /** FM-K-4: every tag exists, belongs to a key type for products and is active, or the product has it already. */
    void checkKeys(List<Long> keyIds, @Nullable Product current, Map<Long, KeyTag> found,
            List<FieldViolation> violations) {
        if (new HashSet<>(keyIds).size() != keyIds.size()) {
            violations.add(new FieldViolation(KEYS_FIELD, ErrorCodes.FIELD_DUPLICATE));
        }
        Set<Long> carried = current == null ? Set.of() : current.getKeyIds();
        for (int index = 0; index < keyIds.size(); index++) {
            String field = KEYS_FIELD + "[" + index + "]";
            KeyTag key = found.get(keyIds.get(index));
            if (key == null) {
                violations.add(new FieldViolation(field, ErrorCodes.FIELD_UNKNOWN_ID));
            } else if (key.usage() != KeyUsage.PRODUCT) {
                violations.add(new FieldViolation(field, ErrorCodes.FIELD_KEY_NOT_FOR_PRODUCTS));
            } else if (!key.active() && !carried.contains(key.id())) {
                violations.add(new FieldViolation(field, ErrorCodes.FIELD_REFERENCE_INACTIVE));
            }
        }
    }

    /** FM-P-2: one level only. The caller has locked the product and the parent ({@link ProductRules#lock}). */
    private @Nullable Product parent(@Nullable Long parentId, @Nullable Product current,
            ProductHierarchy hierarchy, List<FieldViolation> violations) {
        Product parent = record(PARENT_FIELD, parentId, products, hierarchy::isActive, current,
                Product::getParentProduct, violations);
        if (parent == null) {
            return null;
        }
        if (parent.equals(current)) {
            violations.add(new FieldViolation(PARENT_FIELD, ErrorCodes.FIELD_PARENT_IS_SELF));
        } else if (hierarchy.isChild(parent)) {
            violations.add(new FieldViolation(PARENT_FIELD, ErrorCodes.FIELD_PARENT_IS_CHILD));
        } else if (current != null && hierarchy.hasChildren(current)) {
            violations.add(new FieldViolation(PARENT_FIELD, ErrorCodes.FIELD_PRODUCT_HAS_CHILDREN));
        }
        return parent;
    }

    private @Nullable Unit nutritionRefUnit(@Nullable NutritionDraft nutrition, @Nullable Unit defaultUnit,
            @Nullable Product current, List<FieldViolation> violations) {
        if (nutrition == null) {
            return null;
        }
        if (nutrition.refUnitId() != null) {
            return unit(NUTRITION_UNIT_FIELD, nutrition.refUnitId(), current, Product::getNutritionRefUnit, violations);
        }
        if (defaultUnit == null) {
            violations.add(new FieldViolation(NUTRITION_UNIT_FIELD, ErrorCodes.FIELD_NOT_NULL));
        }
        return defaultUnit;
    }

    private @Nullable Unit unit(String field, @Nullable Long id, @Nullable Product current,
            Function<Product, @Nullable Unit> currentUnit, List<FieldViolation> violations) {
        return find(field, id, units, Unit::isActive, current == null ? null : currentUnit.apply(current),
                ErrorCodes.FIELD_UNIT_UNKNOWN, violations);
    }

    private static <T extends BaseEntity> @Nullable T record(String field, @Nullable Long id,
            JpaRepository<T, Long> repository, Predicate<T> active, @Nullable Product current,
            Function<Product, @Nullable T> currentRecord, List<FieldViolation> violations) {
        return find(field, id, repository, active, current == null ? null : currentRecord.apply(current),
                ErrorCodes.FIELD_UNKNOWN_ID, violations);
    }

    /**
     * The record with this id, which exists and is active or was chosen before.
     *
     * @param current the record chosen until now, {@code null} when there is none
     */
    static <T extends BaseEntity> @Nullable T find(String field, @Nullable Long id, JpaRepository<T, Long> repository,
            Predicate<T> active, @Nullable T current, String unknownCode, List<FieldViolation> violations) {
        if (id == null) {
            return null;
        }
        T found = repository.findById(id).orElse(null);
        if (found == null) {
            violations.add(new FieldViolation(field, unknownCode));
        } else if (!active.test(found) && !Objects.equals(found, current)) {
            violations.add(new FieldViolation(field, ErrorCodes.FIELD_REFERENCE_INACTIVE));
        }
        return found;
    }
}
