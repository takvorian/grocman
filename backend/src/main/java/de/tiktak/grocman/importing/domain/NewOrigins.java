package de.tiktak.grocman.importing.domain;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Where the records of a stage came from, as far as it is not known yet. Collected while the stage saves its records
 * and written together afterwards ({@link ImportMappings#save}): a write beside every record would cost a statement each.
 */
final class NewOrigins {

    /** What a record of the source is from now on. */
    record Moved(long internalId, boolean created) {
    }

    private final List<ImportMapping> added = new ArrayList<>();
    private final Map<Long, Moved> moved = new HashMap<>();

    /**
     * Notes what a record of the source is in GrocMan.
     *
     * @param known the mapping it had, if any: it follows
     * @param created whether an import created the record of GrocMan
     */
    void note(@Nullable ImportMapping known, ImportSource source, SourceRef record, long internalId,
            boolean created) {
        if (known == null) {
            added.add(new ImportMapping(source, record.entity(), record.externalId(), internalId, created));
        } else if (known.getInternalId() != internalId) {
            moved.put(known.getId(), new Moved(internalId, created));
        }
    }

    /** Whether there is nothing to write. */
    boolean isEmpty() {
        return added.isEmpty() && moved.isEmpty();
    }

    List<ImportMapping> added() {
        return List.copyOf(added);
    }

    /** By the id of the mapping. */
    Map<Long, Moved> moved() {
        return Map.copyOf(moved);
    }
}
