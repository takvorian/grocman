package de.tiktak.grocman.barcode.domain;

import de.tiktak.grocman.masterdata.domain.NamedRecord;
import de.tiktak.grocman.masterdata.domain.NutritionValues;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import org.jspecify.annotations.Nullable;

/**
 * What a service knows about a product, cleaned but not yet matched with the own units and product groups: those may
 * change while the answer is in the cache.
 *
 * @param content as text, e.g. {@code 6 x 0,33 l}; {@link ContentText} reads it
 * @param categories from the most specific to the most general, only those in the language asked for
 * @param pictureAddress on the server of the service; only {@link LookupPictureService} loads it
 * @param productAddress the page of the product at the service, for the attribution (D34 (b))
 */
public record ServiceProduct(String name, @Nullable String brand, @Nullable String content, List<String> categories,
        @Nullable ServiceNutrition nutrition, @Nullable String pictureAddress, @Nullable String productAddress) {

    /** Longest name taken over: the longest a product can have. */
    static final int NAME_MAX_LENGTH = NamedRecord.NAME_MAX_LENGTH;
    /** Longest brand, content and category taken over. */
    static final int TEXT_MAX_LENGTH = 100;
    static final int MOST_CATEGORIES = 10;

    public ServiceProduct {
        categories = List.copyOf(categories);
    }

    /** The same product with every text changed; the numbers stay. */
    ServiceProduct withTexts(UnaryOperator<String> change) {
        return new ServiceProduct(change.apply(name), changed(brand, change), changed(content, change),
                categories.stream().map(change).toList(), nutrition, changed(pictureAddress, change),
                changed(productAddress, change));
    }

    private static @Nullable String changed(@Nullable String text, UnaryOperator<String> change) {
        return text == null ? null : change.apply(text);
    }

    /** The known values as text. */
    Map<LookupField, String> values() {
        Map<LookupField, @Nullable Object> all = new EnumMap<>(LookupField.class);
        all.put(LookupField.NAME, name);
        all.put(LookupField.BRAND, brand);
        all.put(LookupField.CONTENT, content);
        all.put(LookupField.CATEGORY, categories.isEmpty() ? null : String.join(", ", categories));
        all.put(LookupField.PICTURE, pictureAddress);
        all.put(LookupField.PRODUCT_PAGE, productAddress);
        if (nutrition != null) {
            NutritionValues known = nutrition.values();
            all.put(LookupField.ENERGY_KCAL, known.energyKcal());
            all.put(LookupField.FAT, known.fat());
            all.put(LookupField.SATURATED_FAT, known.saturatedFat());
            all.put(LookupField.CARBOHYDRATES, known.carbohydrates());
            all.put(LookupField.SUGAR, known.sugar());
            all.put(LookupField.FIBRE, known.fibre());
            all.put(LookupField.PROTEIN, known.protein());
            all.put(LookupField.SALT, known.salt());
        }
        Map<LookupField, String> texts = new EnumMap<>(LookupField.class);
        all.forEach((field, value) -> {
            if (value != null) {
                texts.put(field, value.toString());
            }
        });
        return texts;
    }
}
