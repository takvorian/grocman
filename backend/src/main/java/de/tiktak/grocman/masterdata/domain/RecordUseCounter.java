package de.tiktak.grocman.masterdata.domain;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * How a module reports that it uses master records (units, container types, locations, stores, product groups, states,
 * actions, products): it declares a Spring bean implementing this interface in its {@code domain}, one per
 * {@link RecordUse} (products: default and consume location, default store, units, …; stock: stock entries per location,
 * state and product; …). {@link RecordUses} sums them; this module needs no change when a counter is added. Without any
 * counter every count is 0. A record with a use is only deactivated, never deleted. {@link #of} makes a counter of a
 * grouped query.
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

    /** A counter for {@code use} with the grouped query {@code count}, which may leave out unused ids. */
    static RecordUseCounter of(RecordUse use, Function<Collection<Long>, List<UsageCount>> count) {
        return new RecordUseCounter() {
            @Override
            public RecordUse use() {
                return use;
            }

            @Override
            public Map<Long, Long> countUses(Collection<Long> ids) {
                return count.apply(ids).stream().collect(Collectors.toMap(UsageCount::id, UsageCount::count));
            }
        };
    }
}
