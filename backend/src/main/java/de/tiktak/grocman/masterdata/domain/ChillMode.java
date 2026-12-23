package de.tiktak.grocman.masterdata.domain;

/**
 * How the date from which a product must be chilled is proposed (FM-CH-1); label
 * {@code common.enum.ChillMode.<VALUE>}.
 */
public enum ChillMode {

    /** Never proposed. */
    NONE,
    /** {@code chillDays} before the due date. */
    DAYS_BEFORE_DUE,
    /** {@code chillDays} after the purchase. */
    DAYS_AFTER_PURCHASE
}
