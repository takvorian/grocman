package de.tiktak.grocman.masterdata.domain;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * The one place that knows how often container types are used: the sum over every {@link ContainerTypeUsageCounter}
 * bean. Until the products (M1) and stock (M2) modules add theirs every count is 0.
 */
@Component
public class ContainerTypeUsages {

    private final ObjectProvider<ContainerTypeUsageCounter> counters;

    ContainerTypeUsages(ObjectProvider<ContainerTypeUsageCounter> counters) {
        this.counters = counters;
    }

    /** Uses per container type id over all counters; every given id is present, 0 when unused. */
    public Map<Long, Long> count(Collection<Long> containerTypeIds) {
        Map<Long, Long> total = new HashMap<>();
        containerTypeIds.forEach(id -> total.put(id, 0L));
        if (containerTypeIds.isEmpty()) {
            return total;
        }
        counters.orderedStream().forEach(counter -> counter.countUses(containerTypeIds)
                .forEach((id, uses) -> total.computeIfPresent(id, (key, sum) -> sum + uses)));
        return total;
    }

    /** Uses of one container type over all counters. */
    public long count(long containerTypeId) {
        return count(List.of(containerTypeId)).get(containerTypeId);
    }
}
