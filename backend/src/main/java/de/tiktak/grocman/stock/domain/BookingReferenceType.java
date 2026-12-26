package de.tiktak.grocman.stock.domain;

/** What a transaction belongs to in another module (column {@code reference_type}); set by the later modules. */
public enum BookingReferenceType {
    RECIPE_STEP, COOKING, SHOPPING_ITEM, STOCKTAKING
}
