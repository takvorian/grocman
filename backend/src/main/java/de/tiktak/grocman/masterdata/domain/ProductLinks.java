package de.tiktak.grocman.masterdata.domain;

import org.jspecify.annotations.Nullable;

/**
 * The ids of the master records a product refers to (FM-P). A record chosen anew must be active; the current one may be
 * inactive.
 *
 * @param stockUnitId required (FM-P-1); {@code null} is refused unless a default applies
 * @param purchaseUnitId {@code null}: bought in the stock unit
 * @param consumeUnitId {@code null}: consumed in the stock unit
 */
public record ProductLinks(@Nullable Long productGroupId, @Nullable Long parentProductId, @Nullable Long stockUnitId,
        @Nullable Long purchaseUnitId, @Nullable Long consumeUnitId, @Nullable Long defaultContainerTypeId,
        @Nullable Long defaultLocationId, @Nullable Long consumeLocationId, @Nullable Long defaultStoreId) {

    ProductLinks withDefaults(@Nullable Long defaultStockUnit, @Nullable Long defaultLocation) {
        return new ProductLinks(productGroupId, parentProductId, stockUnitId == null ? defaultStockUnit : stockUnitId,
                purchaseUnitId, consumeUnitId, defaultContainerTypeId,
                defaultLocationId == null ? defaultLocation : defaultLocationId, consumeLocationId, defaultStoreId);
    }
}
