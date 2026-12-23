package de.tiktak.grocman.barcode.domain;

import java.util.Arrays;
import java.util.Optional;

/**
 * The four databases of the Open Food Facts family (FM-BC-5, D33). They share one interface and one catalogue of
 * barcodes: each product is in exactly one of them.
 */
public enum OpenFactsDatabase {

    FOOD("openFoodFacts", "Open Food Facts", "openfoodfacts.org", "food"),
    BEAUTY("openBeautyFacts", "Open Beauty Facts", "openbeautyfacts.org", "beauty"),
    PRODUCTS("openProductsFacts", "Open Products Facts", "openproductsfacts.org", "product"),
    PET_FOOD("openPetFoodFacts", "Open Pet Food Facts", "openpetfoodfacts.org", "petfood");

    private final String identifier;
    private final String displayName;
    private final String domain;
    private final String productType;

    OpenFactsDatabase(String identifier, String displayName, String domain, String productType) {
        this.identifier = identifier;
        this.displayName = displayName;
        this.domain = domain;
        this.productType = productType;
    }

    static Optional<OpenFactsDatabase> ofProductType(String productType) {
        return Arrays.stream(values()).filter(database -> database.productType.equals(productType)).findFirst();
    }

    String identifier() {
        return identifier;
    }

    String displayName() {
        return displayName;
    }

    String webAddress() {
        return "https://world." + domain;
    }

    String pictureHost() {
        return "images." + domain;
    }

    /** Nutrition values elsewhere are empty or, for pet food, follow other rules. */
    boolean hasNutrition() {
        return this == FOOD;
    }
}
