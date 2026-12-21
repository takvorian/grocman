package de.tiktak.grocman.masterdata.domain;

import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * The one place that knows how often master records are used: the sum per {@link RecordUse} over every
 * {@link RecordUseCounter} bean of the application. Until the products and stock modules add their counters, only the
 * actions of this module count (a state proposed by an action).
 */
@Component
public class RecordUses {

    private final ObjectProvider<RecordUseCounter> counters;

    RecordUses(ObjectProvider<RecordUseCounter> counters) {
        this.counters = counters;
    }

    /** The uses per id; every given id is present, with every use of {@code kind}. */
    public Map<Long, UseCounts> count(RecordKind kind, Collection<Long> ids) {
        Map<Long, Map<RecordUse, Long>> totals = new HashMap<>();
        ids.forEach(id -> totals.put(id, zeros(kind)));
        if (!ids.isEmpty()) {
            counters.orderedStream().filter(counter -> counter.use().kind() == kind)
                    .forEach(counter -> counter.countUses(ids).forEach((id, uses) -> {
                        Map<RecordUse, Long> total = totals.get(id);
                        if (total != null) {
                            total.merge(counter.use(), uses, Long::sum);
                        }
                    }));
        }
        Map<Long, UseCounts> result = new HashMap<>();
        totals.forEach((id, counts) -> result.put(id, new UseCounts(counts)));
        return result;
    }

    /** The uses of one record. */
    public UseCounts count(RecordKind kind, long id) {
        return count(kind, List.of(id)).get(id);
    }

    private static Map<RecordUse, Long> zeros(RecordKind kind) {
        Map<RecordUse, Long> zeros = new EnumMap<>(RecordUse.class);
        for (RecordUse use : RecordUse.values()) {
            if (use.kind() == kind) {
                zeros.put(use, 0L);
            }
        }
        return zeros;
    }
}
