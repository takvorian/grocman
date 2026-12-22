package de.tiktak.grocman.masterdata.domain;

/** What a unit measures (FM-U, W07.1); label {@code common.enum.UnitKind.<VALUE>}. Informative only: no rule depends on it. */
public enum UnitKind {

    WEIGHT,
    VOLUME,
    COUNT,
    /** A package of any kind (package, can, jar, bottle, bunch): its content differs per product or barcode. */
    PACKAGE,
    /** Kitchen measures (tablespoon, teaspoon, cup, pinch). */
    KITCHEN
}
