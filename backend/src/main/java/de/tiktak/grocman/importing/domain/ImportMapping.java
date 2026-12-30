package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/**
 * Which GrocMan record a record of the source became (FM-IMP-1). The record may have been deleted since: there is no
 * foreign key, because the number belongs to the table of the {@link ImportEntity}.
 */
@Entity
public class ImportMapping extends BaseEntity {

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private ImportSource source;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private ImportEntity entity;

    @Column(nullable = false, updatable = false)
    private String externalId;

    @Column(nullable = false)
    private long internalId;

    @Column(nullable = false)
    private boolean recordCreated;

    protected ImportMapping() {
    }

    ImportMapping(ImportSource source, ImportEntity entity, String externalId, long internalId,
            boolean recordCreated) {
        this.source = source;
        this.entity = entity;
        this.externalId = externalId;
        this.internalId = internalId;
        this.recordCreated = recordCreated;
    }

    String getExternalId() {
        return externalId;
    }

    long getInternalId() {
        return internalId;
    }

    /** Whether an import created the record; {@code false}: it was there before and was only recognised. */
    boolean isRecordCreated() {
        return recordCreated;
    }

    /** The record of the source is another one of GrocMan from now on. */
    void follow(long newInternalId, boolean created) {
        internalId = newInternalId;
        recordCreated = created;
    }
}
