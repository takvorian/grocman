package de.tiktak.grocman.importing.domain;

/** The stages of an import in their order (FM-IMP-2); each is one transaction. */
public enum ImportStageKey {

    /** Units, global conversions, locations, stores, product groups. */
    BASIC_MASTER_DATA,
    /** Products with their conversions. */
    PRODUCTS,
    /** The present stock, booked as one transaction (FM-IMP-3). */
    STOCK
}
