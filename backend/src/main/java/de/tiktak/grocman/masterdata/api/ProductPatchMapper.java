package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.masterdata.domain.NamedAmounts;
import de.tiktak.grocman.masterdata.domain.NutritionDraft;
import de.tiktak.grocman.masterdata.domain.NutritionValues;
import de.tiktak.grocman.masterdata.domain.ProductAmounts;
import de.tiktak.grocman.masterdata.domain.ProductBehaviour;
import de.tiktak.grocman.masterdata.domain.ProductChange;
import de.tiktak.grocman.masterdata.domain.ProductDraft;
import de.tiktak.grocman.masterdata.domain.ProductLinks;
import de.tiktak.grocman.masterdata.domain.ShelfLife;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Maps bulk changes of products (FM-P-7): a field that was sent replaces that of the product. */
@Component
public class ProductPatchMapper {

    private static final NutritionDraft NO_NUTRITION = new NutritionDraft(null, null,
            new NutritionValues(null, null, null, null, null, null, null, null));

    public List<ProductChange> toChanges(ProductsPatchRequest request) {
        return request.products().stream().map(patch -> new ProductChange(patch.id(), patch.version(),
                patch.parentProductId().orElse(null),
                new NamedAmounts(patch.quickConsumeAmount().isPresent(), patch.minStockAmount().isPresent()),
                product -> apply(patch, product))).toList();
    }

    private static ProductDraft apply(ProductPatchRequest patch, ProductDraft product) {
        return new ProductDraft(patch.name().orElse(product.name()), patch.description().orElse(product.description()),
                patch.kind().orElse(product.kind()), patch.labelText().orElse(product.labelText()),
                patch.active().orElse(product.active()), apply(patch, product.links()),
                apply(patch, product.behaviour()), apply(patch, product.amounts()), apply(patch, product.shelfLife()),
                nutrition(patch, product.nutrition()), patch.keyIds().orElse(product.keyIds()));
    }

    private static ProductLinks apply(ProductPatchRequest patch, ProductLinks links) {
        return new ProductLinks(patch.productGroupId().orElse(links.productGroupId()),
                patch.parentProductId().orElse(links.parentProductId()),
                patch.stockUnitId().orElse(links.stockUnitId()), patch.purchaseUnitId().orElse(links.purchaseUnitId()),
                patch.consumeUnitId().orElse(links.consumeUnitId()),
                patch.defaultContainerTypeId().orElse(links.defaultContainerTypeId()),
                patch.defaultLocationId().orElse(links.defaultLocationId()),
                patch.consumeLocationId().orElse(links.consumeLocationId()),
                patch.defaultStoreId().orElse(links.defaultStoreId()));
    }

    private static ProductBehaviour apply(ProductPatchRequest patch, ProductBehaviour behaviour) {
        return new ProductBehaviour(patch.stockTracked().orElse(behaviour.stockTracked()),
                patch.checkStockInRecipes().orElse(behaviour.checkStockInRecipes()),
                patch.freezable().orElse(behaviour.freezable()),
                patch.openedCountsAsMissing().orElse(behaviour.openedCountsAsMissing()),
                patch.moveOnOpen().orElse(behaviour.moveOnOpen()));
    }

    private static ProductAmounts apply(ProductPatchRequest patch, ProductAmounts amounts) {
        return new ProductAmounts(patch.quickConsumeAmount().orElse(amounts.quickConsumeAmount()),
                patch.minStockAmount().orElse(amounts.minStockAmount()),
                patch.tareWeight().orElse(amounts.tareWeight()));
    }

    private static ShelfLife apply(ProductPatchRequest patch, ShelfLife shelfLife) {
        return new ShelfLife(patch.dueType().orElse(shelfLife.dueType()),
                patch.neverExpires().orElse(shelfLife.neverExpires()),
                patch.defaultDueDays().orElse(shelfLife.defaultDueDays()),
                patch.dueDaysAfterOpen().orElse(shelfLife.dueDaysAfterOpen()),
                patch.dueDaysAfterFreezing().orElse(shelfLife.dueDaysAfterFreezing()),
                patch.dueDaysAfterThawing().orElse(shelfLife.dueDaysAfterThawing()),
                patch.chillMode().orElse(shelfLife.chillMode()), patch.chillDays().orElse(shelfLife.chillDays()));
    }

    /** Without any value, reference included, there is no table, as in the CSV file (FM-NU-1). */
    private static @Nullable NutritionDraft nutrition(ProductPatchRequest patch, @Nullable NutritionDraft current) {
        if (!patch.nutrition().isPresent()) {
            return current;
        }
        NutritionPatchRequest changes = patch.nutrition().value();
        if (changes == null) {
            return null;
        }
        NutritionDraft changed = apply(changes, current == null ? NO_NUTRITION : current);
        return NO_NUTRITION.equals(changed) ? null : changed;
    }

    private static NutritionDraft apply(NutritionPatchRequest patch, NutritionDraft nutrition) {
        NutritionValues values = nutrition.values();
        return new NutritionDraft(patch.refAmount().orElse(nutrition.refAmount()),
                patch.refUnitId().orElse(nutrition.refUnitId()),
                new NutritionValues(patch.energyKcal().orElse(values.energyKcal()), patch.fat().orElse(values.fat()),
                        patch.saturatedFat().orElse(values.saturatedFat()),
                        patch.carbohydrates().orElse(values.carbohydrates()), patch.sugar().orElse(values.sugar()),
                        patch.fibre().orElse(values.fibre()), patch.protein().orElse(values.protein()),
                        patch.salt().orElse(values.salt())));
    }
}
