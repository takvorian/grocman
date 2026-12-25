package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.KeyTag;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Products as they are read: with their tags, use counts and nutrition values. */
@Component
class ProductViews {

    private final NutritionCheck nutritionCheck;
    private final BookingKeyService keys;
    private final RecordUses uses;

    ProductViews(NutritionCheck nutritionCheck, BookingKeyService keys, RecordUses uses) {
        this.nutritionCheck = nutritionCheck;
        this.keys = keys;
        this.uses = uses;
    }

    /** One product with its nutrition warnings (FM-NU-4). */
    ProductView view(Product product) {
        return viewsWithWarnings(List.of(product)).getFirst();
    }

    /** Several products with their nutrition warnings, in their order: no query per product. */
    List<ProductView> viewsWithWarnings(List<Product> products) {
        List<Set<NutritionWarning>> warnings = nutritionCheck.warnings(products.stream()
                .map(NutritionCheck.Subject::of).toList());
        return views(products, warnings);
    }

    /** Several products by id, in their order, without nutrition warnings: no query per product. */
    Map<Long, ProductView> views(List<Product> products) {
        return views(products, null).stream().collect(Collectors.toMap(ProductView::id, Function.identity(),
                (first, _) -> first, LinkedHashMap::new));
    }

    private List<ProductView> views(List<Product> products, @Nullable List<Set<NutritionWarning>> warnings) {
        Map<Long, UseCounts> counts = uses.count(RecordKind.PRODUCT, products.stream().map(Product::getId).toList());
        Map<Long, KeyTag> tags = tags(products.stream().flatMap(product -> product.getKeyIds().stream())
                .collect(Collectors.toSet()));
        List<ProductView> views = new ArrayList<>();
        for (int index = 0; index < products.size(); index++) {
            Product product = products.get(index);
            views.add(ProductView.of(product, nutrition(product, warnings == null ? null : warnings.get(index)), tags,
                    counts.get(product.getId())));
        }
        return views;
    }

    private static @Nullable NutritionView nutrition(Product product, @Nullable Set<NutritionWarning> warnings) {
        Unit refUnit = product.getNutritionRefUnit();
        return refUnit == null ? null : new NutritionView(product.getNutritionRefAmount(), UnitSummary.of(refUnit),
                product.getNutritionValues(), warnings);
    }

    /** The keys by id, in display order. */
    private Map<Long, KeyTag> tags(Collection<Long> keyIds) {
        Map<Long, KeyTag> tags = new LinkedHashMap<>();
        keys.findTags(keyIds).forEach(tag -> tags.put(tag.id(), tag));
        return tags;
    }
}
