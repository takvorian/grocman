package de.tiktak.grocman.barcode.domain;

/**
 * What a service can tell about a product (FM-BC-2, FM-NU-1); label {@code common.enum.LookupField.<VALUE>}. A freely
 * configured service names a JSON path for each it has (FM-BC-6). Nutrition values are for 100 g, or 100 ml when the
 * content is a volume.
 */
public enum LookupField {

    NAME,
    BRAND,
    CONTENT,
    CATEGORY,
    PICTURE,
    PRODUCT_PAGE,
    ENERGY_KCAL,
    /** Used only when there are no kcal. */
    ENERGY_KJ,
    FAT,
    SATURATED_FAT,
    CARBOHYDRATES,
    SUGAR,
    FIBRE,
    PROTEIN,
    SALT
}
