package de.tiktak.grocman.key.domain;

import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.test.context.TestComponent;

/**
 * FM-K-3: stands in for the usage counters of later modules (products M1, bookings M2). Tests add it with
 * {@code @Import(TestKeyUsageCounter.class)} and mark keys as used; unmarked keys are unused.
 */
@TestComponent
public class TestKeyUsageCounter implements KeyUsageCounter {

    private final Map<Long, Long> uses = new ConcurrentHashMap<>();

    /** Marks the key as used {@code count} times. */
    public void use(long keyId, long count) {
        uses.put(keyId, count);
    }

    @Override
    public Map<Long, Long> countUses(Collection<Long> keyIds) {
        Map<Long, Long> result = new ConcurrentHashMap<>();
        keyIds.forEach(id -> {
            Long count = uses.get(id);
            if (count != null) {
                result.put(id, count);
            }
        });
        return result;
    }

    @Override
    public Set<String> foreignKeys() {
        return Set.of();
    }
}
