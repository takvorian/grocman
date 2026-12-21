package de.tiktak.grocman.masterdata.domain;

import java.util.Collection;
import java.util.Map;

/**
 * How another module reports that it uses locations, stores, product groups, states or actions: it declares a Spring
 * bean implementing this interface in its {@code domain}, one per {@link RecordUse} (products: default and consume
 * location, default store, product group; stock: stock entries per location and state; …). {@link RecordUses} sums
 * them; this module needs no change when a counter is added. Without any counter every count is 0.
 *
 * <p>Implementations must be cheap for a few hundred ids (one grouped query), count within the caller's transaction,
 * take no locks and write nothing. A record deleted concurrently with a new use is still refused by the foreign key of
 * the using table.
 */
public interface RecordUseCounter {

    /** What this counter counts. */
    RecordUse use();

    /**
     * How often each of the given records is used in the way {@link #use()} names.
     *
     * @param ids ids of records of {@code use().kind()} (never empty)
     * @return the number of uses per id; unused ids may be missing
     */
    Map<Long, Long> countUses(Collection<Long> ids);
}
