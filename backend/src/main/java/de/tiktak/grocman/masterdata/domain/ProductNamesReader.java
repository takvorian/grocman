package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.KeyTypeService;
import de.tiktak.grocman.key.domain.KeyTypeView;
import de.tiktak.grocman.key.domain.KeyUsage;
import de.tiktak.grocman.key.domain.KeyView;
import de.tiktak.grocman.masterdata.domain.NameDirectory.Entry;
import de.tiktak.grocman.masterdata.persistence.ContainerTypeRepository;
import de.tiktak.grocman.masterdata.persistence.LocationRepository;
import de.tiktak.grocman.masterdata.persistence.NamedRecordRepository;
import de.tiktak.grocman.masterdata.persistence.ProductGroupRepository;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import de.tiktak.grocman.masterdata.persistence.StoreRepository;
import de.tiktak.grocman.masterdata.persistence.UnitRepository;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

/**
 * Reads the names of all records a product can refer to, active or not (W06.5). A unit is also named by its
 * abbreviation, a tag also as {@code <key type>: <key>}, because key names are unique only within their key type.
 */
@Component
class ProductNamesReader {

    private static final String TYPE_SEPARATOR = ": ";
    private static final Pageable ALL_KEYS = PageRequest.of(0, 500, Sort.by("id"));

    private final UnitRepository units;
    private final ProductRepository products;
    private final ProductGroupRepository groups;
    private final ContainerTypeRepository containerTypes;
    private final LocationRepository locations;
    private final StoreRepository stores;
    private final KeyTypeService keyTypes;
    private final BookingKeyService keys;

    ProductNamesReader(UnitRepository units, ProductRepository products, ProductGroupRepository groups,
            ContainerTypeRepository containerTypes, LocationRepository locations, StoreRepository stores,
            KeyTypeService keyTypes, BookingKeyService keys) {
        this.units = units;
        this.products = products;
        this.groups = groups;
        this.containerTypes = containerTypes;
        this.locations = locations;
        this.stores = stores;
        this.keyTypes = keyTypes;
        this.keys = keys;
    }

    ProductNames read() {
        Map<ProductColumn.CellType, NameDirectory> records = new EnumMap<>(ProductColumn.CellType.class);
        records.put(ProductColumn.CellType.UNIT, new NameDirectory(units.findAll().stream()
                .map(unit -> new Entry(unit.getId(), List.of(unit.getName(), unit.getAbbreviation()))).toList()));
        records.put(ProductColumn.CellType.PRODUCT, new NameDirectory(products.findNames().stream()
                .map(product -> new Entry(product.id(), product.name())).toList()));
        records.put(ProductColumn.CellType.CONTAINER_TYPE, new NameDirectory(containerTypes.findAll().stream()
                .map(type -> new Entry(type.getId(), type.getName())).toList()));
        records.put(ProductColumn.CellType.PRODUCT_GROUP, names(groups));
        records.put(ProductColumn.CellType.LOCATION, names(locations));
        records.put(ProductColumn.CellType.STORE, names(stores));
        records.put(ProductColumn.CellType.TAGS, tags());
        return new ProductNames(records);
    }

    private static NameDirectory names(NamedRecordRepository<?> repository) {
        return new NameDirectory(repository.findAll().stream()
                .map(record -> new Entry(record.getId(), record.getName())).toList());
    }

    private NameDirectory tags() {
        List<Entry> tags = new ArrayList<>();
        for (KeyTypeView type : all(page -> keyTypes.list(KeyUsage.PRODUCT, page))) {
            for (KeyView key : all(page -> keys.list(type.id(), page))) {
                tags.add(new Entry(key.id(), List.of(key.name(), type.name() + TYPE_SEPARATOR + key.name())));
            }
        }
        return new NameDirectory(tags);
    }

    private static <T> List<T> all(Function<Pageable, Page<T>> list) {
        List<T> all = new ArrayList<>();
        Pageable next = ALL_KEYS;
        while (next.isPaged()) {
            Page<T> page = list.apply(next);
            all.addAll(page.getContent());
            next = page.nextPageable();
        }
        return all;
    }
}
