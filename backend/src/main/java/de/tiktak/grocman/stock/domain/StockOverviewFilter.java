package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.LocationType;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Filter of the stock overview (FM-S-5, W03.1); {@code null} and an empty set mean "any". An id nothing has matches
 * nothing.
 *
 * @param text part of the name of the product, or its barcode
 * @param storeId where the entry was bought
 * @param keyIds products with at least one of these tags (FM-K-4)
 * @param statuses products and entries with at least one of these
 */
public record StockOverviewFilter(@Nullable String text, @Nullable Long locationId,
        @Nullable LocationType locationType, @Nullable Long productGroupId, @Nullable Long stateId,
        @Nullable Long storeId, Set<Long> keyIds, Set<StockStatus> statuses) {

    /** Everything in stock. */
    static final StockOverviewFilter ALL = new StockOverviewFilter(null, null, null, null, null, null, Set.of(),
            Set.of());

    /** Whether it asks for something only an entry has: then products without stock match nothing. */
    boolean concernsEntries() {
        return locationId != null || locationType != null || stateId != null || storeId != null;
    }

    boolean matches(OpenEntry entry) {
        return matches(locationId, entry.locationId()) && matches(locationType, entry.locationType())
                && matches(stateId, entry.stateId()) && matches(storeId, entry.storeId());
    }

    boolean matchesGroup(StockedProduct product) {
        return matches(productGroupId, product.productGroupId());
    }

    private static boolean matches(@Nullable Object wanted, @Nullable Object value) {
        return wanted == null || wanted.equals(value);
    }
}
