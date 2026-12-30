package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import org.jspecify.annotations.Nullable;

/**
 * Which GrocMan record a record of the source became (FM-IMP-1). The record may have been deleted since: there is no
 * foreign key, because the number belongs to the table of the {@link ImportEntity}.
 */
@Entity
public class ImportMapping extends BaseEntity {

    private static final int EXTERNAL_NAME_LENGTH = 255;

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

    /** What the source calls the record, where that tells whether it is still the same one: the file of a picture. */
    @Column(length = EXTERNAL_NAME_LENGTH)
    private @Nullable String externalName;

    /** The record of GrocMan it belongs to, where a new owner makes it another one: the product of a picture. */
    private @Nullable Long ownerId;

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

    @Nullable String getExternalName() {
        return externalName;
    }

    @Nullable Long getOwnerId() {
        return ownerId;
    }

    /** A name as it is noted: no file system has a longer one. */
    static String externalNameOf(String name) {
        return LogText.cut(LogText.storable(name), EXTERNAL_NAME_LENGTH);
    }

    /** Notes under which name the record was read and to which record of GrocMan it belongs. */
    void belongsTo(long owner, String name) {
        ownerId = owner;
        externalName = externalNameOf(name);
    }

    /** The record of the source is another one of GrocMan from now on. */
    void follow(long newInternalId, boolean created) {
        internalId = newInternalId;
        recordCreated = created;
    }
}
