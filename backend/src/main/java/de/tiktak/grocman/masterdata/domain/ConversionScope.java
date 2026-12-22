package de.tiktak.grocman.masterdata.domain;

/**
 * Where a unit conversion applies (FM-U-1); label {@code common.enum.ConversionScope.<VALUE>}. Per scope and pair of
 * units there is at most one conversion, independent of the direction.
 */
public enum ConversionScope {

    /** For every product. */
    GLOBAL,
    /** For one product (and, through FM-U-3, for the products it is the parent of). */
    PRODUCT,
    /** For one barcode of a product: the content of that package (FM-P-4). */
    BARCODE
}
