package de.tiktak.grocman.masterdata.domain;

/**
 * The ways in which other records use a master record, each counted by a {@link RecordUseCounter}. The dialogs show
 * the named uses (W08.1: stock entries and "consume location for n products"; W10: products of a store or product
 * group); every use, named or {@code …_OTHER}, prevents deletion (FM conventions: deactivate instead). A later module
 * reports through one of these constants, so the API of this module does not change when it arrives: uses the
 * dialogs do not name count as {@code …_OTHER}.
 */
public enum RecordUse {
    /** Stock entries in the location (stock, M2). */
    LOCATION_STOCK_ENTRIES(RecordKind.LOCATION),
    /** Products whose default location it is (products, M1). */
    LOCATION_DEFAULT_FOR_PRODUCTS(RecordKind.LOCATION),
    /** Products whose consume location it is (products, M1; W08.1). */
    LOCATION_CONSUME_FOR_PRODUCTS(RecordKind.LOCATION),
    /** Any other use, e.g. the target location of a product transition or the scope of a stocktaking. */
    LOCATION_OTHER(RecordKind.LOCATION),
    /** Products whose default store it is (products, M1; W10.1). */
    STORE_PRODUCTS(RecordKind.STORE),
    /** Any other use: barcodes, stock entries, prices, receipts, receipt aliases, shopping list items. */
    STORE_OTHER(RecordKind.STORE),
    /** Products in the group (products, M1; W10.3). */
    PRODUCT_GROUP_PRODUCTS(RecordKind.PRODUCT_GROUP),
    /** Any other use. */
    PRODUCT_GROUP_OTHER(RecordKind.PRODUCT_GROUP),
    /** Stock entries in the state (stock, M2; FM-ST-2). */
    STATE_STOCK_ENTRIES(RecordKind.STATE),
    /** Actions proposing the state as their result (this module). */
    STATE_ACTIONS(RecordKind.STATE),
    /** Product transitions from or to the state (M1-B4; FM-ST-1). */
    STATE_TRANSITIONS(RecordKind.STATE),
    /** Any other use, e.g. recipe ingredients requiring the state (FM-ST-6). */
    STATE_OTHER(RecordKind.STATE),
    /** Product transitions of the action (M1-B4; FM-ST-1). */
    ACTION_TRANSITIONS(RecordKind.ACTION),
    /** Any other use. */
    ACTION_OTHER(RecordKind.ACTION);

    private final RecordKind kind;

    RecordUse(RecordKind kind) {
        this.kind = kind;
    }

    /** The kind of record this use refers to. */
    public RecordKind kind() {
        return kind;
    }
}
