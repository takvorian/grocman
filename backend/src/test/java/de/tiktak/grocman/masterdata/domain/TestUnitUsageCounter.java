package de.tiktak.grocman.masterdata.domain;

import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.test.context.TestComponent;

/**
 * Stands in for the unit usage counters of later modules (products M1, stock M2, recipes). Tests add it with
 * {@code @Import} and mark units as used; unmarked units are unused here.
 */
@TestComponent
public class TestUnitUsageCounter implements UnitUsageCounter {

    private final Map<Long, Long> uses = new ConcurrentHashMap<>();

    /** Marks the unit as used {@code count} times. */
    public void use(long unitId, long count) {
        uses.put(unitId, count);
    }

    @Override
    public Map<Long, Long> countUses(Collection<Long> unitIds) {
        Map<Long, Long> result = new ConcurrentHashMap<>();
        unitIds.forEach(id -> {
            Long count = uses.get(id);
            if (count != null) {
                result.put(id, count);
            }
        });
        return result;
    }
}
