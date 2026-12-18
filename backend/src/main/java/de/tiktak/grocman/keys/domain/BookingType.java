package de.tiktak.grocman.keys.domain;

/**
 * The booking types of the stock journal (Pflichtenheft 1, section 6). Each has at most one key type (FM-BK-4); the
 * label is the text {@code common.enum.BookingType.<VALUE>}. The stock module (M2) uses this enum for its bookings.
 */
public enum BookingType {

    /** Purchase (FM-BK-7). */
    PURCHASE,
    /** Consumption (FM-BK-8). */
    CONSUME,
    /** Spoilage (FM-BK-9). */
    SPOIL,
    /** Opening (FM-BK-10). */
    OPEN,
    /** Transfer to another location (FM-BK-11). */
    TRANSFER,
    /** Split of a stock entry (FM-BK-13). */
    SPLIT,
    /** Merge of stock entries (FM-BK-14). */
    MERGE,
    /** State change (FM-BK-15). */
    STATE_CHANGE,
    /** Stocktaking and correction (FM-BK-16). */
    INVENTORY,
    /** Result of cooking put into stock (FM-BK-17). */
    PRODUCE,
    /** Reversal of a booking (FM-BK-3). */
    REVERSAL
}
