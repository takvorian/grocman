package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.domain.TimePrecision;
import de.tiktak.grocman.masterdata.persistence.ProductRepository;
import de.tiktak.grocman.masterdata.persistence.ProductSpecifications;
import de.tiktak.grocman.setting.domain.SettingsService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Component;

/** Finds products by filter and sort order: the list and its CSV export select the same way (W06.5). */
@Component
class ProductQuery {

    static final String CREATED_SINCE_FIELD = "createdSince";
    /**
     * Sort properties of the API that are not attributes: names sort by comparison key (D11), and products without a
     * value come last on every database.
     */
    private static final Map<String, String> SORT_ALIASES = Map.of(
            "name", "normalizedName",
            "productGroup", "productGroup.normalizedName",
            "defaultLocation", "defaultLocation.normalizedName",
            "defaultStore", "defaultStore.normalizedName",
            "stockTracked", "behaviour.stockTracked",
            "minStockAmount", "amounts.minStockAmount");

    private final ProductRepository products;
    private final SettingsService settings;

    ProductQuery(ProductRepository products, SettingsService settings) {
        this.products = products;
        this.settings = settings;
    }

    /**
     * One page of products.
     *
     * @throws de.tiktak.grocman.common.error.ValidationException 400 for a day no database can store
     */
    Page<Product> find(ProductFilter filter, Pageable pageable) {
        return products.findAll(ProductSpecifications.matching(filter, startOf(filter.createdSince())),
                SortAliases.replaceNullsLast(pageable, SORT_ALIASES));
    }

    /** The first instant of a day in the time zone of the installation (Q-NF-5). */
    private @Nullable Instant startOf(@Nullable LocalDate day) {
        LocalDate storable = TimePrecision.requireStorable(CREATED_SINCE_FIELD, day);
        return storable == null ? null : storable.atStartOfDay(settings.timeZone()).toInstant();
    }
}
