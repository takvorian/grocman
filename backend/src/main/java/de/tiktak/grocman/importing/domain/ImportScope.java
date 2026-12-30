package de.tiktak.grocman.importing.domain;

/** What a run imports (W26.2). A scope can take several stages. */
public enum ImportScope {

    /** Units, conversions, locations, stores, product groups, products and their barcodes. */
    MASTER_DATA,
    /** The pictures of the products imported before or in the same run. */
    PICTURES
}
