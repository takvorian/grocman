package de.tiktak.grocman.masterdata.domain;

/**
 * The levels of the conversion resolution, most specific first (FM-U-3): for every pair of units the conversion of
 * the earliest level that has one is used. Label {@code common.enum.ResolutionLevel.<VALUE>}; each step of a
 * calculation path names the level its conversion came from.
 */
public enum ResolutionLevel {

    /** A conversion of the scanned barcode ({@link ConversionScope#BARCODE}). */
    BARCODE,
    /** A conversion of the product itself ({@link ConversionScope#PRODUCT}). */
    PRODUCT,
    /** A conversion of the product's parent product ({@link ConversionScope#PRODUCT}, FM-P-2). */
    PARENT_PRODUCT,
    /** A global conversion ({@link ConversionScope#GLOBAL}). */
    GLOBAL
}
