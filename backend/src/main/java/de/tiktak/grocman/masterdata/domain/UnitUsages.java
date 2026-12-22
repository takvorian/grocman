package de.tiktak.grocman.masterdata.domain;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/** The one place that knows how often units are used: the sum over every {@link UnitUsageCounter} bean. */
@Component
public class UnitUsages {

    private final ObjectProvider<UnitUsageCounter> counters;

    UnitUsages(ObjectProvider<UnitUsageCounter> counters) {
        this.counters = counters;
    }

    /** Uses per unit id over all counters; every given id is present, 0 when unused. */
    public Map<Long, Long> count(Collection<Long> unitIds) {
        Map<Long, Long> total = new HashMap<>();
        unitIds.forEach(id -> total.put(id, 0L));
        if (unitIds.isEmpty()) {
            return total;
        }
        counters.orderedStream().forEach(counter -> counter.countUses(unitIds)
                .forEach((id, uses) -> total.computeIfPresent(id, (key, sum) -> sum + uses)));
        return total;
    }

    /** Uses of one unit over all counters. */
    public long count(long unitId) {
        return count(List.of(unitId)).get(unitId);
    }
}
