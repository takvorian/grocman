package de.tiktak.grocman.importing.domain;

/** The stages of an import in their order (FM-IMP-2). */
public enum ImportStageKey {

    /** Units, global conversions, locations, stores, product groups. */
    BASIC_MASTER_DATA(false),
    /** Products with their conversions. */
    PRODUCTS(false),
    /** The barcodes of the products. */
    BARCODES(false),
    /** The present stock, booked as one transaction (FM-IMP-3). */
    STOCK(false),
    /** The pictures of the products. */
    PICTURES(true);

    private final boolean savingEachRecord;

    ImportStageKey(boolean savingEachRecord) {
        this.savingEachRecord = savingEachRecord;
    }

    /**
     * Whether every record is a transaction of its own, so that what was saved is kept whatever happens to the rest;
     * else the whole stage is one transaction.
     */
    boolean isSavingEachRecord() {
        return savingEachRecord;
    }
}
