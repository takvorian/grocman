package de.tiktak.grocman.masterdata.domain;

import java.util.Map;

/**
 * How often one record is used, per {@link RecordUse} of its kind.
 *
 * @param counts every use of the record's kind, 0 when unused
 */
public record UseCounts(Map<RecordUse, Long> counts) {

    public UseCounts {
        counts = Map.copyOf(counts);
    }

    /** The count of one use; 0 for a use of another kind. */
    public long of(RecordUse use) {
        return counts.getOrDefault(use, 0L);
    }

    /** All uses together: a record with a total above 0 can only be deactivated, not deleted. */
    public long total() {
        return counts.values().stream().mapToLong(Long::longValue).sum();
    }
}
