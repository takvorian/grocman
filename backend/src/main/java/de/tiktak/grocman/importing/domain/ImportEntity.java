package de.tiktak.grocman.importing.domain;

/** The kinds of imported records; label {@code common.enum.ImportEntity.<VALUE>}. Stored by name. */
public enum ImportEntity {

    /** Grocy: {@code quantity_units}. */
    UNIT,
    /** Grocy: {@code quantity_unit_conversions}. */
    UNIT_CONVERSION,
    /** Grocy: {@code locations}. */
    LOCATION,
    /** Grocy: {@code shopping_locations}. */
    STORE,
    /** Grocy: {@code product_groups}. */
    PRODUCT_GROUP,
    /** Grocy: {@code products}. */
    PRODUCT,
    /** Grocy: {@code quantity_unit_conversions} with a product. */
    PRODUCT_CONVERSION,
    /** Grocy: {@code product_barcodes}. */
    BARCODE,
    /** Grocy: {@code stock}. */
    STOCK_ENTRY,
    /** Grocy: the picture of a product, under the number of the product. */
    PICTURE
}
