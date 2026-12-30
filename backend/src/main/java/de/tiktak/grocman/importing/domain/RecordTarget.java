package de.tiktak.grocman.importing.domain;

import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The GrocMan record one or several records of Grocy become: those whose names are equal for GrocMan share one, and the
 * first of them decides its values.
 */
final class RecordTarget<D> {

    private final GrocyRecord leader;
    private final @Nullable StoredRecord<D> stored;
    private final List<GrocyRecord> followers = new ArrayList<>();
    private @Nullable Long createdId;
    private boolean available = true;

    /** @param stored {@code null}: it is created */
    RecordTarget(GrocyRecord leader, @Nullable StoredRecord<D> stored) {
        this.leader = leader;
        this.stored = stored;
    }

    GrocyRecord leader() {
        return leader;
    }

    @Nullable StoredRecord<D> stored() {
        return stored;
    }

    List<GrocyRecord> followers() {
        return followers;
    }

    /** {@code false}: there is no such record in GrocMan and will be none. */
    boolean isAvailable() {
        return available;
    }

    void giveUp() {
        available = false;
    }

    void created(long id) {
        createdId = id;
    }

    /** Its number in GrocMan; for a new one only once it has been created. */
    long id() {
        if (stored != null) {
            return stored.id();
        }
        if (createdId == null) {
            throw new IllegalStateException("Not created yet: " + leader.ref());
        }
        return createdId;
    }
}
