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
    private boolean active;

    /**
     * @param stored {@code null}: it is created
     * @param active whether it can be chosen, as far as nothing changes about it
     */
    RecordTarget(GrocyRecord leader, @Nullable StoredRecord<D> stored, boolean active) {
        this.leader = leader;
        this.stored = stored;
        this.name = stored == null ? leader.name() : stored.name();
        this.active = active;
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

    /** Whether it can be chosen after the import. */
    boolean isActive() {
        return active;
    }

    /** The import gives it other values. */
    void changed(String newName, boolean newActive) {
        name = newName;
        active = newActive;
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

    /** Its number in GrocMan, or one below 0 that stands for it until it is created. */
    long id() {
        return stored != null ? stored.id() : createdId != null ? createdId : -leader.row().id();
    }
}
