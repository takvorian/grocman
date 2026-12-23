package de.tiktak.grocman.masterdata.domain;

/**
 * What a unit measures (FM-U, W07.1); label {@code common.enum.UnitKind.<VALUE>}. It decides the default reference
 * unit of nutrition values ({@link ProductDefaults}) and whether a purchase or stock unit stands for a package
 * ({@link BarcodeConversions}), and which global conversions tell that two units measure the same
 * ({@link UnitConverter}).
 */
public enum UnitKind {

    WEIGHT,
    VOLUME,
    COUNT,
    /** A package of any kind (package, can, jar, bottle, bunch): its content differs per product or barcode. */
    PACKAGE,
    /** Kitchen measures (tablespoon, teaspoon, cup, pinch). */
    KITCHEN;

    /** Whether a unit of this kind has a size of its own, unlike a package or a piece. */
    boolean isMeasure() {
        return this == WEIGHT || this == VOLUME || this == KITCHEN;
    }
}
