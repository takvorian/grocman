package de.tiktak.grocman.masterdata.domain;

import org.jspecify.annotations.Nullable;

/**
 * The records {@link ProductLinks} and {@link NutritionDraft} name, found and checked by
 * {@link ProductReferenceFinder}.
 */
record ProductReferences(@Nullable ProductGroup productGroup, @Nullable Product parentProduct, Unit stockUnit,
        @Nullable Unit purchaseUnit, @Nullable Unit consumeUnit, @Nullable ContainerType defaultContainerType,
        @Nullable Location defaultLocation, @Nullable Location consumeLocation, @Nullable Store defaultStore,
        @Nullable Unit nutritionRefUnit) {

    ProductReferences withParent(Product parent) {
        return new ProductReferences(productGroup, parent, stockUnit, purchaseUnit, consumeUnit, defaultContainerType,
                defaultLocation, consumeLocation, defaultStore, nutritionRefUnit);
    }
}
