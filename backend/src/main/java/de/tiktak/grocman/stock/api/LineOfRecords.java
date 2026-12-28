package de.tiktak.grocman.stock.api;

import org.jspecify.annotations.Nullable;

/** The line of a request that gives product, unit, location and store by id or by name (API-SCRIPT-2). */
interface LineOfRecords {

    @Nullable Long productId();

    @Nullable String productName();

    /** Id or abbreviation (API-C-9). */
    @Nullable String unit();

    @Nullable String unitName();

    @Nullable Long locationId();

    @Nullable String locationName();

    @Nullable Long storeId();

    @Nullable String storeName();
}
