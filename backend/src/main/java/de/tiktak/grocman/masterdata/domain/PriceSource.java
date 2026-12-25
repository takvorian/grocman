package de.tiktak.grocman.masterdata.domain;

/** Where a price entry comes from (FM-PR-2, FM-PR-3). Only {@link #MANUAL} ones are changed and deleted by the user. */
public enum PriceSource {
    /** A purchase booking (FM-PR-2). */
    PURCHASE,
    /** A line of a receipt taken over without a booking (FM-RC-9). */
    RECEIPT,
    /** Entered by hand, e.g. from a leaflet. */
    MANUAL,
    /** A purchase of the imported system (FM-IMP-3). */
    IMPORT
}
