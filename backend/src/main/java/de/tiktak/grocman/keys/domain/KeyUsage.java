package de.tiktak.grocman.keys.domain;

/**
 * What the keys of a key type are attached to (FM-K-1, FM-K-4); label {@code common.enum.KeyUsage.<VALUE>}. Fixed
 * when the key type is created. Further targets (e.g. recipes) are added as new values.
 */
public enum KeyUsage {

    /** Keys classify bookings of the assigned booking types (FM-BK-4). */
    BOOKING,
    /** Keys are tags on products (FM-K-4); such a key type has no booking types and is never required. */
    PRODUCT
}
