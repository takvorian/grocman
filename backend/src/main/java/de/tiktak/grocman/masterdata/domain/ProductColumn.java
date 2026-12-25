package de.tiktak.grocman.masterdata.domain;

import de.tiktak.grocman.common.text.UniqueNames;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The columns of the CSV file of products, in their order (W06.5). The names do not depend on the language; they are
 * those of the product in the API, a reference without {@code Id}.
 */
public enum ProductColumn {

    ID("id", "id", CellType.ID),
    NAME("name", "name", CellType.NAME),
    DESCRIPTION("description", "description", CellType.TEXT),
    KIND("kind", "kind", CellType.PRODUCT_KIND),
    LABEL_TEXT("labelText", "labelText", CellType.LINE),
    ACTIVE("active", "active", CellType.BOOLEAN),
    PRODUCT_GROUP("productGroup", "productGroupId", CellType.PRODUCT_GROUP),
    PARENT_PRODUCT("parentProduct", "parentProductId", CellType.PRODUCT),
    STOCK_UNIT("stockUnit", "stockUnitId", CellType.UNIT),
    PURCHASE_UNIT("purchaseUnit", "purchaseUnitId", CellType.UNIT),
    CONSUME_UNIT("consumeUnit", "consumeUnitId", CellType.UNIT),
    DEFAULT_CONTAINER_TYPE("defaultContainerType", "defaultContainerTypeId", CellType.CONTAINER_TYPE),
    DEFAULT_LOCATION("defaultLocation", "defaultLocationId", CellType.LOCATION),
    CONSUME_LOCATION("consumeLocation", "consumeLocationId", CellType.LOCATION),
    DEFAULT_STORE("defaultStore", "defaultStoreId", CellType.STORE),
    STOCK_TRACKED("stockTracked", "stockTracked", CellType.BOOLEAN),
    CHECK_STOCK_IN_RECIPES("checkStockInRecipes", "checkStockInRecipes", CellType.BOOLEAN),
    FREEZABLE("freezable", "freezable", CellType.BOOLEAN),
    OPENED_COUNTS_AS_MISSING("openedCountsAsMissing", "openedCountsAsMissing", CellType.BOOLEAN),
    MOVE_ON_OPEN("moveOnOpen", "moveOnOpen", CellType.BOOLEAN),
    QUICK_CONSUME_AMOUNT("quickConsumeAmount", "quickConsumeAmount", CellType.DECIMAL),
    MIN_STOCK_AMOUNT("minStockAmount", "minStockAmount", CellType.DECIMAL),
    TARE_WEIGHT("tareWeight", "tareWeight", CellType.DECIMAL),
    DUE_TYPE("dueType", "dueType", CellType.DUE_TYPE),
    NEVER_EXPIRES("neverExpires", "neverExpires", CellType.BOOLEAN),
    DEFAULT_DUE_DAYS("defaultDueDays", "defaultDueDays", CellType.INTEGER),
    DUE_DAYS_AFTER_OPEN("dueDaysAfterOpen", "dueDaysAfterOpen", CellType.INTEGER),
    DUE_DAYS_AFTER_FREEZING("dueDaysAfterFreezing", "dueDaysAfterFreezing", CellType.INTEGER),
    DUE_DAYS_AFTER_THAWING("dueDaysAfterThawing", "dueDaysAfterThawing", CellType.INTEGER),
    CHILL_MODE("chillMode", "chillMode", CellType.CHILL_MODE),
    CHILL_DAYS("chillDays", "chillDays", CellType.INTEGER),
    KEYS("keys", "keyIds", CellType.TAGS),
    NUTRITION_REF_AMOUNT("nutritionRefAmount", "nutrition.refAmount", CellType.DECIMAL),
    NUTRITION_REF_UNIT("nutritionRefUnit", "nutrition.refUnitId", CellType.UNIT),
    ENERGY_KCAL("energyKcal", "nutrition.energyKcal", CellType.DECIMAL),
    FAT("fat", "nutrition.fat", CellType.DECIMAL),
    SATURATED_FAT("saturatedFat", "nutrition.saturatedFat", CellType.DECIMAL),
    CARBOHYDRATES("carbohydrates", "nutrition.carbohydrates", CellType.DECIMAL),
    SUGAR("sugar", "nutrition.sugar", CellType.DECIMAL),
    FIBRE("fibre", "nutrition.fibre", CellType.DECIMAL),
    PROTEIN("protein", "nutrition.protein", CellType.DECIMAL),
    SALT("salt", "nutrition.salt", CellType.DECIMAL);

    /** What a cell holds; references hold the name of a record. */
    enum CellType {
        ID, NAME, TEXT, LINE, BOOLEAN, INTEGER, DECIMAL, PRODUCT_KIND, DUE_TYPE, CHILL_MODE, UNIT, PRODUCT,
        PRODUCT_GROUP, CONTAINER_TYPE, LOCATION, STORE, TAGS
    }

    /** Every column that is a field of the product. */
    static final List<ProductColumn> FIELDS = Arrays.stream(values()).filter(column -> column != ID).toList();
    private static final Map<String, ProductColumn> BY_FIELD = Arrays.stream(values())
            .collect(Collectors.toMap(ProductColumn::field, Function.identity()));

    private final String header;
    private final String field;
    private final CellType type;

    ProductColumn(String header, String field, CellType type) {
        this.header = header;
        this.field = field;
        this.type = type;
    }

    /** The name in the first line of the file. */
    public String header() {
        return header;
    }

    /** The field as the requests of the API name it. */
    String field() {
        return field;
    }

    CellType type() {
        return type;
    }

    static Optional<ProductColumn> ofHeader(String header) {
        String name = UniqueNames.displayName(header);
        return Arrays.stream(values()).filter(column -> column.header.equalsIgnoreCase(name)).findFirst();
    }

    /** The column of a violated field, that of {@code keyIds[2]} being {@link #KEYS}. */
    static ProductColumn ofField(String field) {
        return BY_FIELD.get(field.replaceFirst("\\[\\d+]$", ""));
    }
}
