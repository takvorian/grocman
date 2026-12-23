package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/**
 * A product as one value per {@link ProductColumn}: references as ids, tags as list of ids. The one place that knows
 * which column is which field of a {@link ProductDraft}.
 */
final class ProductValues {

    private final Map<ProductColumn, Object> values = new EnumMap<>(ProductColumn.class);

    ProductValues(ProductDraft draft) {
        set(ProductColumn.NAME, draft.name());
        set(ProductColumn.DESCRIPTION, draft.description());
        set(ProductColumn.KIND, draft.kind());
        set(ProductColumn.LABEL_TEXT, draft.labelText());
        set(ProductColumn.ACTIVE, draft.active());
        setLinks(draft.links());
        setBehaviour(draft.behaviour());
        set(ProductColumn.QUICK_CONSUME_AMOUNT, draft.amounts().quickConsumeAmount());
        set(ProductColumn.MIN_STOCK_AMOUNT, draft.amounts().minStockAmount());
        set(ProductColumn.TARE_WEIGHT, draft.amounts().tareWeight());
        setShelfLife(draft.shelfLife());
        set(ProductColumn.KEYS, draft.keyIds());
        if (draft.nutrition() != null) {
            setNutrition(draft.nutrition());
        }
    }

    private void setLinks(ProductLinks links) {
        set(ProductColumn.PRODUCT_GROUP, links.productGroupId());
        set(ProductColumn.PARENT_PRODUCT, links.parentProductId());
        set(ProductColumn.STOCK_UNIT, links.stockUnitId());
        set(ProductColumn.PURCHASE_UNIT, links.purchaseUnitId());
        set(ProductColumn.CONSUME_UNIT, links.consumeUnitId());
        set(ProductColumn.DEFAULT_CONTAINER_TYPE, links.defaultContainerTypeId());
        set(ProductColumn.DEFAULT_LOCATION, links.defaultLocationId());
        set(ProductColumn.CONSUME_LOCATION, links.consumeLocationId());
        set(ProductColumn.DEFAULT_STORE, links.defaultStoreId());
    }

    private void setBehaviour(ProductBehaviour behaviour) {
        set(ProductColumn.STOCK_TRACKED, behaviour.stockTracked());
        set(ProductColumn.CHECK_STOCK_IN_RECIPES, behaviour.checkStockInRecipes());
        set(ProductColumn.FREEZABLE, behaviour.freezable());
        set(ProductColumn.OPENED_COUNTS_AS_MISSING, behaviour.openedCountsAsMissing());
        set(ProductColumn.MOVE_ON_OPEN, behaviour.moveOnOpen());
    }

    private void setShelfLife(ShelfLife shelfLife) {
        set(ProductColumn.DUE_TYPE, shelfLife.dueType());
        set(ProductColumn.NEVER_EXPIRES, shelfLife.neverExpires());
        set(ProductColumn.DEFAULT_DUE_DAYS, shelfLife.defaultDueDays());
        set(ProductColumn.DUE_DAYS_AFTER_OPEN, shelfLife.dueDaysAfterOpen());
        set(ProductColumn.DUE_DAYS_AFTER_FREEZING, shelfLife.dueDaysAfterFreezing());
        set(ProductColumn.DUE_DAYS_AFTER_THAWING, shelfLife.dueDaysAfterThawing());
        set(ProductColumn.CHILL_MODE, shelfLife.chillMode());
        set(ProductColumn.CHILL_DAYS, shelfLife.chillDays());
    }

    private void setNutrition(NutritionDraft nutrition) {
        NutritionValues known = nutrition.values();
        set(ProductColumn.NUTRITION_REF_AMOUNT, nutrition.refAmount());
        set(ProductColumn.NUTRITION_REF_UNIT, nutrition.refUnitId());
        set(ProductColumn.ENERGY_KCAL, known.energyKcal());
        set(ProductColumn.FAT, known.fat());
        set(ProductColumn.SATURATED_FAT, known.saturatedFat());
        set(ProductColumn.CARBOHYDRATES, known.carbohydrates());
        set(ProductColumn.SUGAR, known.sugar());
        set(ProductColumn.FIBRE, known.fibre());
        set(ProductColumn.PROTEIN, known.protein());
        set(ProductColumn.SALT, known.salt());
    }

    /** @param value {@code null}: none */
    void set(ProductColumn column, @Nullable Object value) {
        if (value == null) {
            values.remove(column);
        } else {
            values.put(column, value);
        }
    }

    /** The value; {@code null} when there is none. */
    @Nullable Object get(ProductColumn column) {
        return values.get(column);
    }

    ProductDraft toDraft() {
        return new ProductDraft(required(ProductColumn.NAME, String.class),
                value(ProductColumn.DESCRIPTION, String.class), required(ProductColumn.KIND, ProductKind.class),
                value(ProductColumn.LABEL_TEXT, String.class), is(ProductColumn.ACTIVE),
                new ProductLinks(id(ProductColumn.PRODUCT_GROUP), id(ProductColumn.PARENT_PRODUCT),
                        id(ProductColumn.STOCK_UNIT), id(ProductColumn.PURCHASE_UNIT), id(ProductColumn.CONSUME_UNIT),
                        id(ProductColumn.DEFAULT_CONTAINER_TYPE), id(ProductColumn.DEFAULT_LOCATION),
                        id(ProductColumn.CONSUME_LOCATION), id(ProductColumn.DEFAULT_STORE)),
                new ProductBehaviour(is(ProductColumn.STOCK_TRACKED), is(ProductColumn.CHECK_STOCK_IN_RECIPES),
                        is(ProductColumn.FREEZABLE), is(ProductColumn.OPENED_COUNTS_AS_MISSING),
                        is(ProductColumn.MOVE_ON_OPEN)),
                new ProductAmounts(amount(ProductColumn.QUICK_CONSUME_AMOUNT), amount(ProductColumn.MIN_STOCK_AMOUNT),
                        amount(ProductColumn.TARE_WEIGHT)),
                new ShelfLife(required(ProductColumn.DUE_TYPE, DueType.class), is(ProductColumn.NEVER_EXPIRES),
                        days(ProductColumn.DEFAULT_DUE_DAYS), days(ProductColumn.DUE_DAYS_AFTER_OPEN),
                        days(ProductColumn.DUE_DAYS_AFTER_FREEZING), days(ProductColumn.DUE_DAYS_AFTER_THAWING),
                        required(ProductColumn.CHILL_MODE, ChillMode.class), days(ProductColumn.CHILL_DAYS)),
                nutrition(), tags());
    }

    /** A product has a nutrition table when any of its values is there. */
    private @Nullable NutritionDraft nutrition() {
        NutritionValues known = new NutritionValues(amount(ProductColumn.ENERGY_KCAL), amount(ProductColumn.FAT),
                amount(ProductColumn.SATURATED_FAT), amount(ProductColumn.CARBOHYDRATES),
                amount(ProductColumn.SUGAR), amount(ProductColumn.FIBRE), amount(ProductColumn.PROTEIN),
                amount(ProductColumn.SALT));
        BigDecimal refAmount = amount(ProductColumn.NUTRITION_REF_AMOUNT);
        Long refUnit = id(ProductColumn.NUTRITION_REF_UNIT);
        return Stream.of(refAmount, refUnit).allMatch(Objects::isNull) && known.equals(NutritionValues.UNKNOWN) ? null
                : new NutritionDraft(refAmount, refUnit, known);
    }

    private List<Long> tags() {
        return ((Collection<?>) values.getOrDefault(ProductColumn.KEYS, List.of())).stream().map(Long.class::cast)
                .toList();
    }

    private boolean is(ProductColumn column) {
        return required(column, Boolean.class);
    }

    private @Nullable Long id(ProductColumn column) {
        return value(column, Long.class);
    }

    private @Nullable Integer days(ProductColumn column) {
        return value(column, Integer.class);
    }

    private @Nullable BigDecimal amount(ProductColumn column) {
        return value(column, BigDecimal.class);
    }

    private <T> T required(ProductColumn column, Class<T> type) {
        return Objects.requireNonNull(value(column, type), column::header);
    }

    private <T> @Nullable T value(ProductColumn column, Class<T> type) {
        return type.cast(values.get(column));
    }
}
