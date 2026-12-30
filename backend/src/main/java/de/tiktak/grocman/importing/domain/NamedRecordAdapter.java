package de.tiktak.grocman.importing.domain;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * What {@link NamedRecordPlan} needs to know about one kind of named records; {@code D} is what its service saves.
 */
interface NamedRecordAdapter<D> {

    ImportEntity entity();

    /** Every record GrocMan has. */
    List<StoredRecord<D>> stored();

    /** What Grocy knows laid over what GrocMan has (FM-IMP-1); an empty text of Grocy replaces nothing. */
    D merged(D current, GrocyRecord record, StageContext context);

    /** A new record, after asking what Grocy does not know; {@code null} when an answer is missing. */
    @Nullable D created(GrocyRecord record, Map<Long, RecordTarget<D>> targets, StageContext context);

    /** The order new records are created in. */
    default Comparator<GrocyRecord> creationOrder() {
        return Comparator.comparingLong(record -> record.row().id());
    }

    long create(D draft);

    void update(StoredRecord<D> stored, D draft);
}
