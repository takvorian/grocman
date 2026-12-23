package de.tiktak.grocman.masterdata.domain;

/** What the import of a CSV file does with one product (W06.5). */
public enum ProductImportAction {
    /** No product has the name: it is added. */
    CREATED,
    /** At least one field changes. */
    CHANGED,
    /** The file says what is stored already. */
    UNCHANGED
}
