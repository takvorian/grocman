package de.tiktak.grocman.barcode.domain;

/** What asking one service came to; label {@code common.enum.AttemptResult.<VALUE>}. */
public enum AttemptResult {

    FOUND,
    NOT_FOUND,
    /** Another service of the same family has the product (D34 (c)). */
    OTHER_SERVICE,
    /** See {@link LookupFailure}. */
    FAILED
}
