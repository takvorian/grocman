package de.tiktak.grocman.common.domain;

/**
 * The booking types of the stock journal (Pflichtenheft 1, section 6). Each has at most one key type (FM-BK-4); the
 * label is the text {@code common.enum.BookingType.<VALUE>}. The modules {@code key} and {@code stock} use it, and
 * problems name the bookings that stand in the way of a request by it.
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
