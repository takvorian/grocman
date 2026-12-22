package de.tiktak.grocman.masterdata.domain;

import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.test.context.TestComponent;

/**
 * FM-CT-1: stands in for the container type usage counters of later modules (products M1, stock entries M2). Tests
 * add it with {@code @Import} and mark container types as used.
 */
@TestComponent
public class TestContainerTypeUsageCounter implements ContainerTypeUsageCounter {

    private final Map<Long, Long> uses = new ConcurrentHashMap<>();

    /** Marks the container type as used {@code count} times. */
    public void use(long containerTypeId, long count) {
        uses.put(containerTypeId, count);
    }

    @Override
    public Map<Long, Long> countUses(Collection<Long> containerTypeIds) {
        Map<Long, Long> result = new ConcurrentHashMap<>();
        containerTypeIds.forEach(id -> {
            Long count = uses.get(id);
            if (count != null) {
                result.put(id, count);
            }
        });
        return result;
    }
}
