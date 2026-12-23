package de.tiktak.grocman.key.domain;

import de.tiktak.grocman.common.domain.UniqueViolations;
import de.tiktak.grocman.common.error.ConflictException;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

/**
 * The one place that knows how often keys are used (FM-K-3, W22.2, W22.4): the sum over every
 * {@link KeyUsageCounter} bean of the application. Until the products (M1) and stock (M2) modules add their counters
 * there is none, so every count is 0 and every key may be deleted; the response shape stays the same.
 */
@Component
public class KeyUsages {

    private final ObjectProvider<KeyUsageCounter> counters;

    KeyUsages(ObjectProvider<KeyUsageCounter> counters) {
        this.counters = counters;
    }

    /** Uses per key id over all counters; every given id is present, 0 when unused. */
    public Map<Long, Long> count(Collection<Long> keyIds) {
        Map<Long, Long> total = new HashMap<>();
        keyIds.forEach(id -> total.put(id, 0L));
        if (keyIds.isEmpty()) {
            return total;
        }
        counters.orderedStream().forEach(counter -> counter.countUses(keyIds)
                .forEach((id, uses) -> total.computeIfPresent(id, (key, sum) -> sum + uses)));
        return total;
    }

    /** Whether at least one of the keys is used anywhere. */
    public boolean anyInUse(Collection<Long> keyIds) {
        return count(keyIds).values().stream().anyMatch(uses -> uses > 0);
    }

    /** Whether the database refused a deletion because a key got a use after the count (FM-K-3). */
    private boolean isUse(DataIntegrityViolationException rejected) {
        return counters.orderedStream().flatMap(counter -> counter.foreignKeys().stream())
                .anyMatch(foreignKey -> UniqueViolations.isViolated(rejected, foreignKey));
    }

    /**
     * Runs {@code deletion}, which must flush; one refused because a key is used meanwhile is the conflict
     * {@code inUseCode}, like a use that was counted before.
     */
    void deleteUnused(Runnable deletion, String inUseCode) {
        try {
            deletion.run();
        } catch (DataIntegrityViolationException rejected) {
            if (isUse(rejected)) {
                throw new ConflictException(inUseCode);
            }
            throw rejected;
        }
    }
}
