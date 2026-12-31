package de.tiktak.grocman.importing.domain;

/** What a run imports (W26.2). A scope can take several stages. */
public enum ImportScope {

    /** Units, conversions, locations, stores, product groups, products and their barcodes. */
    MASTER_DATA,
    /** The present stock; it needs the products of this run or an earlier one. */
    STOCK,
    /** The pictures of the products imported before or in the same run. */
    PICTURES
}
