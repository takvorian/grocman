package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.LocationType;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Filter of the stock overview (FM-S-5, W03.1); {@code null} and an empty set mean "any". An id nothing has matches
 * nothing.
 *
 * @param text part of the name of the product, or its barcode
 * @param productId this product
 * @param stockEntryId this entry, while it is in stock
 * @param stateIds entries in one of these states
 * @param withoutState entries without a state (FM-ST-6), together with {@code stateIds} in addition to those
 * @param storeId where the entry was bought
 * @param keyIds products with at least one of these tags (FM-K-4)
 * @param statuses products and entries with at least one of these
 */
public record StockOverviewFilter(@Nullable String text, @Nullable Long productId,
        @Nullable Long stockEntryId, @Nullable Long locationId, @Nullable LocationType locationType,
        @Nullable Long productGroupId, Set<Long> stateIds, boolean withoutState, @Nullable Long storeId,
        Set<Long> keyIds, Set<StockStatus> statuses) {

    /** Everything in stock. */
    static final StockOverviewFilter ALL = new StockOverviewFilter(null, null, null, null, null, null, Set.of(),
            false, null, Set.of(), Set.of());

    /** Whether it asks for something only an entry has: then products without stock match nothing. */
    boolean concernsEntries() {
        return stockEntryId != null || locationId != null || locationType != null || hasStateFilter()
                || storeId != null;
    }

    boolean matches(OpenEntry entry) {
        return matches(stockEntryId, entry.id()) && matches(locationId, entry.locationId())
                && matches(locationType, entry.locationType()) && matchesState(entry.stateId())
                && matches(storeId, entry.storeId());
    }

    private boolean hasStateFilter() {
        return withoutState || !stateIds.isEmpty();
    }

    private boolean matchesState(@Nullable Long stateId) {
        return !hasStateFilter() || (stateId == null ? withoutState : stateIds.contains(stateId));
    }

    /** Whether the product is asked for, as far as {@link StockedProduct} tells. */
    boolean matches(StockedProduct product) {
        return matches(productId, product.id()) && matches(productGroupId, product.productGroupId());
    }

    private static boolean matches(@Nullable Object wanted, @Nullable Object value) {
        return wanted == null || wanted.equals(value);
    }
}
