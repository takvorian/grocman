package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import de.tiktak.grocman.common.domain.ReadCommitted;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.masterdata.persistence.ContainerTypeRepository;
import de.tiktak.grocman.masterdata.persistence.LocationRepository;
import de.tiktak.grocman.masterdata.persistence.ProductBarcodeRepository;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import de.tiktak.grocman.masterdata.persistence.StateRepository;
import de.tiktak.grocman.masterdata.persistence.StoreRepository;
import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The master records that records of other modules refer to (stock entries): finds and checks them like the references
 * of a product, in the transaction of the caller. A record chosen anew must be active, the one a record already has may
 * be inactive.
 */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class RecordReferences {

    private final ProductRepository products;
    private final ProductBarcodeRepository barcodes;
    private final LocationRepository locations;
    private final StoreRepository stores;
    private final ContainerTypeRepository containerTypes;
    private final UnitRepository units;
    private final StateRepository states;

    RecordReferences(ProductRepository products, ProductBarcodeRepository barcodes, LocationRepository locations,
            StoreRepository stores, ContainerTypeRepository containerTypes, UnitRepository units,
            StateRepository states) {
        this.products = products;
        this.barcodes = barcodes;
        this.locations = locations;
        this.stores = stores;
        this.containerTypes = containerTypes;
        this.units = units;
        this.states = states;
    }

    /** The ids a request names, to be read together by {@link #preload}. */
    public record Ids(Set<Long> locations, Set<Long> stores, Set<Long> containerTypes, Set<Long> barcodes) {
    }

    /**
     * Locks the products until the end of the transaction, in the order of their ids: none of them is deleted
     * meanwhile, and their stock units, barcodes and conversions stay. The caller has read none of them before.
     *
     * @return by id; products that do not exist are missing
     */
    public Map<Long, Product> lockProducts(Collection<Long> ids) {
        ReadCommitted.require("Locking products for a booking (FM-BK-1)");
        return ids.isEmpty() ? Map.of() : byId(products.findLockedByIdIn(Set.copyOf(ids)));
    }

    /** The products by id, without a lock. */
    public Map<Long, Product> findProducts(Collection<Long> ids) {
        return byId(products.findAllById(Set.copyOf(ids)));
    }

    /** The states by id, also inactive ones: stock in a state that is no longer offered is still there (FM-ST-2). */
    public Map<Long, State> findStates(Collection<Long> ids) {
        return byId(states.findAllById(Set.copyOf(ids)));
    }

    /**
     * Reads the records named by {@code ids} and those the products refer to with one query per kind, however many
     * there are; the methods below then need none.
     */
    public void preload(Collection<Product> named, Ids ids) {
        units.findAllById(referenced(named, List.of(Product::getStockUnit, Product::getPurchaseUnit,
                Product::getConsumeUnit)));
        locations.findAllById(union(ids.locations(), referenced(named, List.of(Product::getDefaultLocation))));
        containerTypes.findAllById(union(ids.containerTypes(),
                referenced(named, List.of(Product::getDefaultContainerType))));
        stores.findAllById(ids.stores());
        barcodes.findAllById(ids.barcodes());
    }

    public @Nullable Location location(String field, @Nullable Long id, List<FieldViolation> violations) {
        return ProductReferenceFinder.find(field, id, locations, NamedRecord::isActive, null,
                ErrorCodes.FIELD_UNKNOWN_ID, violations);
    }

    public @Nullable Store store(String field, @Nullable Long id, List<FieldViolation> violations) {
        return ProductReferenceFinder.find(field, id, stores, NamedRecord::isActive, null,
                ErrorCodes.FIELD_UNKNOWN_ID, violations);
    }

    /** Reads the states a request names with one query; {@link #state} then needs none. */
    public void preloadStates(Set<Long> ids) {
        states.findAllById(ids);
    }

    public @Nullable State state(String field, @Nullable Long id, List<FieldViolation> violations) {
        return ProductReferenceFinder.find(field, id, states, NamedRecord::isActive, null,
                ErrorCodes.FIELD_UNKNOWN_ID, violations);
    }

    /** @param current the container type the record already has */
    public @Nullable ContainerType containerType(String field, @Nullable Long id, @Nullable ContainerType current,
            List<FieldViolation> violations) {
        return ProductReferenceFinder.find(field, id, containerTypes, ContainerType::isActive, current,
                ErrorCodes.FIELD_UNKNOWN_ID, violations);
    }

    /** A barcode of {@code product}; {@code BARCODE_NOT_OF_PRODUCT} for one of another product. */
    public @Nullable ProductBarcode barcode(String field, @Nullable Long id, Product product,
            List<FieldViolation> violations) {
        ProductBarcode barcode = ProductReferenceFinder.find(field, id, barcodes, _ -> true, null,
                ErrorCodes.FIELD_UNKNOWN_ID, violations);
        if (barcode != null && !barcode.getProduct().equals(product)) {
            violations.add(new FieldViolation(field, ErrorCodes.FIELD_BARCODE_NOT_OF_PRODUCT));
        }
        return barcode;
    }

    private static <T extends BaseEntity> Map<Long, T> byId(List<T> found) {
        return found.stream().collect(Collectors.toMap(BaseEntity::getId, Function.identity()));
    }

    private static Set<Long> referenced(Collection<Product> products,
            List<Function<Product, ? extends @Nullable BaseEntity>> links) {
        return products.stream().flatMap(product -> links.stream().map(link -> link.apply(product)))
                .filter(Objects::nonNull).map(record -> record.getId()).collect(Collectors.toSet());
    }

    private static Set<Long> union(Set<Long> first, Set<Long> second) {
        return Stream.concat(first.stream(), second.stream()).collect(Collectors.toSet());
    }
}
