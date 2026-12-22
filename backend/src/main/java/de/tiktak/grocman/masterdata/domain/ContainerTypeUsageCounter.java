package de.tiktak.grocman.masterdata.domain;

import java.util.Collection;
import java.util.Map;

/**
 * How a module reports that it uses container types: products (default container type, M1) and stock entries (M2)
 * each declare a Spring bean implementing this interface in their {@code domain}. {@link ContainerTypeUsages} sums all
 * of them: a container type in use is only deactivated, never deleted, and the list shows the sum (W08.4: number of
 * stock entries). Implementations follow the rules of {@link UnitUsageCounter}.
 */
public interface ContainerTypeUsageCounter {

    /**
     * How often each of the given container types is used by this module.
     *
     * @param containerTypeIds ids of {@link ContainerType}s (never empty)
     * @return the number of uses per id; container types without a use may be missing
     */
    Map<Long, Long> countUses(Collection<Long> containerTypeIds);
}
