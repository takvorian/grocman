package de.tiktak.grocman.key.domain;

import java.util.Collection;
import java.util.Map;
import java.util.Set;

/**
 * How another module reports that it uses keys (FM-K-3): the products module (M1, product tags) and the stock module
 * (M2, bookings) each declare a Spring bean implementing this interface in their {@code domain}. The keys module
 * collects all of them ({@link KeyUsages}): a key with a use is only deactivated, never deleted, a key type with a used
 * key cannot be deleted, and the use count of the key list (W22.2, W22.4) is the sum over all counters. Without any
 * counter every count is 0. The keys module itself needs no change when a counter is added.
 *
 * <p>Implementations must be cheap for a few hundred ids (one grouped query) and must count within the caller's
 * transaction. Deleting a key type counts while all key type rows are locked ({@code KeyTypeService.delete}), and
 * deleting a key while its key type is locked: use indexed existence or count queries only, take no locks of your own
 * (no pessimistic locks, no writes) and call no other service, so that the lock is held briefly and cannot be part of
 * a deadlock. A key deleted concurrently with a new use is still refused by the foreign key of the using table, which
 * {@link #foreignKeys()} names, so that the answer is the same as from the count.
 */
public interface KeyUsageCounter {

    /**
     * How often each of the given keys is used by this module.
     *
     * @param keyIds ids of {@link BookingKey}s (never empty)
     * @return the number of uses per key id; keys without a use may be missing
     */
    Map<Long, Long> countUses(Collection<Long> keyIds);

    /**
     * Names (lower case, as in the changelog) of this module's foreign keys to {@code booking_key(id)}. A deletion that
     * one of them refuses is answered with {@code KEY_IN_USE} or {@code KEY_TYPE_IN_USE}.
     */
    Set<String> foreignKeys();
}
