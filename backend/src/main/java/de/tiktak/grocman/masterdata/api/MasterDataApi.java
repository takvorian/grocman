package de.tiktak.grocman.masterdata.api;

/** Values the master data controllers share. */
final class MasterDataApi {

    /** Longest text filter of a list. */
    static final int TEXT_FILTER_MAX_LENGTH = 100;
    /** The version parameter of deletions. */
    static final String VERSION_DESCRIPTION = "The version read; alternatively as If-Match header.";
    /** What every order endpoint answers. */
    static final String ORDER_DESCRIPTION = "The list names every record exactly once with the version read. 400 "
            + "VALIDATION_FAILED with DUPLICATE (a record twice) or a missing version; 409 ORDER_MISMATCH when the "
            + "list does not name exactly the current records (one was created or deleted meanwhile: reload), 409 "
            + "CONCURRENT_MODIFICATION when a record changed since it was read. Returns all records in the new order.";

    private MasterDataApi() {
    }
}
