package de.tiktak.grocman.masterdata.domain;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A product as entered (FM-P, W04.2, W05.2); the picture has its own service ({@link ProductPictureService}).
 *
 * @param labelText short text for the label (FM-QR-3), one line; blank means none
 * @param nutrition {@code null}: no nutrition table
 * @param keyIds the tags (FM-K-4), each once
 */
public record ProductDraft(String name, @Nullable String description, ProductKind kind, @Nullable String labelText,
        boolean active, ProductLinks links, ProductBehaviour behaviour, ProductAmounts amounts, ShelfLife shelfLife,
        @Nullable NutritionDraft nutrition, List<Long> keyIds) {

    public ProductDraft {
        keyIds = List.copyOf(keyIds);
    }

    /** The same product as nobody's child. */
    public ProductDraft withoutParent() {
        return withParent(null);
    }

    ProductDraft withParent(@Nullable Long parentId) {
        return withLinks(new ProductLinks(links.productGroupId(), parentId, links.stockUnitId(), links.purchaseUnitId(),
                links.consumeUnitId(), links.defaultContainerTypeId(), links.defaultLocationId(),
                links.consumeLocationId(), links.defaultStoreId()));
    }

    ProductDraft withLinks(ProductLinks newLinks) {
        return new ProductDraft(name, description, kind, labelText, active, newLinks, behaviour, amounts, shelfLife,
                nutrition, keyIds);
    }

    ProductDraft withShelfLife(ShelfLife newShelfLife) {
        return new ProductDraft(name, description, kind, labelText, active, links, behaviour, amounts, newShelfLife,
                nutrition, keyIds);
    }

    ProductDraft withAmounts(ProductAmounts newAmounts) {
        return new ProductDraft(name, description, kind, labelText, active, links, behaviour, newAmounts, shelfLife,
                nutrition, keyIds);
    }
}
