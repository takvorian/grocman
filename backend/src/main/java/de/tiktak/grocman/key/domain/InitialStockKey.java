package de.tiktak.grocman.key.domain;

import org.jspecify.annotations.Nullable;

/**
 * The key initial stock gets by itself when it is booked as one booking type (FM-P-6), and whether it still can.
 *
 * @param key the key as it is called now; {@code null} once it was deleted
 */
public record InitialStockKey(ShippedKey shippedKey, State state, @Nullable KeyRef key) {

    /** A key by its id and its present name. */
    public record KeyRef(long id, String name) {
    }

    /** Whether a booking of the type can carry the key now. In every state but {@link #OFFERED} it gets no key. */
    public enum State {
        /** It is among the active keys of the booking type. */
        OFFERED,
        /** It was deactivated. */
        INACTIVE,
        /** Its key type does not belong to the booking type any more (W22.3). */
        OTHER_BOOKING_TYPE,
        /** It was deleted, alone or with its key type; it never comes back (Q-I18N-7). */
        DELETED
    }
}
