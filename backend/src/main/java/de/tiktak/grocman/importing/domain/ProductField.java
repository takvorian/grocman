package de.tiktak.grocman.importing.domain;

import java.util.Arrays;

/** What a message about a product is about; label {@code server.import.productField.<VALUE>}. */
enum ProductField {

    NAME("name"),
    STOCK_UNIT("stockUnitId"),
    PURCHASE_UNIT("purchaseUnitId"),
    CONSUME_UNIT("consumeUnitId"),
    GROUP("productGroupId"),
    LOCATION("defaultLocationId"),
    CONSUME_LOCATION("consumeLocationId"),
    STORE("defaultStoreId"),
    PARENT("parentProductId"),
    QUICK_CONSUME_AMOUNT("quickConsumeAmount"),
    MIN_STOCK("minStockAmount"),
    TARE("tareWeight"),
    ENERGY("nutrition.energyKcal"),
    DUE_DAYS("defaultDueDays"),
    DAYS_AFTER_OPEN("dueDaysAfterOpen"),
    DAYS_AFTER_FREEZING("dueDaysAfterFreezing"),
    DAYS_AFTER_THAWING("dueDaysAfterThawing"),
    /** Any other one. */
    PRODUCT("");

    private final String property;

    ProductField(String property) {
        this.property = property;
    }

    /** @param property as the rules of the products name it */
    static ProductField of(String property) {
        return Arrays.stream(values()).filter(field -> field.property.equals(property)).findFirst().orElse(PRODUCT);
    }

    ImportArgument label() {
        return ImportArgument.key("server.import.productField." + name());
    }
}
