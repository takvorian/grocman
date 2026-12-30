package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.text.UniqueNames;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The GrocMan record one or several records of Grocy become: those whose names are equal for GrocMan share one, and the
 * leader decides its values.
 */
final class RecordTarget<D> {

    private GrocyRecord leader;
    private final @Nullable StoredRecord<D> stored;
    private final List<GrocyRecord> followers = new ArrayList<>();
    private @Nullable Long createdId;
    private String name;

    /** @param stored {@code null}: it is created */
    RecordTarget(GrocyRecord leader, @Nullable StoredRecord<D> stored) {
        this.leader = leader;
        this.stored = stored;
        this.name = stored == null ? leader.name() : stored.name();
    }

    GrocyRecord leader() {
        return leader;
    }

    /** Another one decides the values from now on. */
    void leadBy(GrocyRecord record) {
        followers.add(leader);
        leader = record;
    }

    /** What the record of GrocMan is called after the import. */
    String name() {
        return name;
    }

    void named(String newName) {
        name = newName;
    }

    /** Whether a record of Grocy is still called like this one, or like the other name it is recognised by. */
    boolean isCalledLike(GrocyRecord record) {
        return UniqueNames.comparisonKey(name).equals(record.key())
                || stored != null && record.key().equals(stored.otherKey());
    }

    @Nullable StoredRecord<D> stored() {
        return stored;
    }

    List<GrocyRecord> followers() {
        return followers;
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
