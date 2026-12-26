package de.tiktak.grocman.masterdata.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/** A storage location (FM-L-1, W08.1): name, description, type, position, active flag. */
@Entity
public class Location extends OrderedRecord {

    /** Column {@code location_type}: {@code type} is a keyword in some SQL dialects. */
    @Enumerated(EnumType.STRING)
    @Column(name = "location_type", nullable = false, length = 20)
    private LocationType type;

    protected Location() {
    }

    /** A new location at position {@code sortOrder}. */
    public Location(LocationDraft draft, int sortOrder) {
        super(draft.name(), draft.description(), draft.active(), sortOrder);
        this.type = draft.type();
    }

    /** Replaces everything the user edits (W08.1, W08.2). */
    public void apply(LocationDraft draft) {
        rename(draft.name());
        describe(draft.description());
        type = draft.type();
        setActive(draft.active());
    }

    public LocationType getType() {
        return type;
    }
}
