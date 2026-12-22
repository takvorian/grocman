package de.tiktak.grocman.masterdata.domain;

import java.util.Collection;
import java.util.Map;

/**
 * How a module reports that it uses units: conversions and container types in this module, products (M1),
 * stock and bookings (M2) and recipes later each declare a Spring bean implementing this interface in their
 * {@code domain}. {@link UnitUsages} sums all of them: a unit with a use is only deactivated, never deleted, and the
 * unit list shows the sum (W07). Adding a counter needs no change here.
 *
 * <p>Implementations count within the caller's transaction with one grouped, indexed query, take no locks and call no
 * other service. A unit deleted concurrently with a new use is still refused by the foreign key of the using table.
 */
public interface UnitUsageCounter {

    /**
     * How often each of the given units is used by this module.
     *
     * @param unitIds ids of {@link Unit}s (never empty)
     * @return the number of uses per unit id; units without a use may be missing
     */
    Map<Long, Long> countUses(Collection<Long> unitIds);
}
