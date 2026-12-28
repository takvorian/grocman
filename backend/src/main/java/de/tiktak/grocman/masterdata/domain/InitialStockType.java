package de.tiktak.grocman.masterdata.domain;

/** As what the initial stock of a new product is booked (FM-P-6); named like the booking types. */
public enum InitialStockType {
    /** Stock that was there already: a correction, without entries in the price history. */
    INVENTORY,
    /** Stock that was bought, with its prices. */
    PURCHASE
}
