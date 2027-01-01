package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/** What a run did with the records of one kind (FM-IMP-5). */
@Entity
public class ImportRunCount extends BaseEntity {

    @Column(nullable = false, updatable = false)
    private long runId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private ImportStageKey stage;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private ImportEntity entity;

    @Column(nullable = false)
    private int readCount;

    @Column(nullable = false)
    private int createdCount;

    @Column(nullable = false)
    private int updatedCount;

    @Column(nullable = false)
    private int unchangedCount;

    @Column(nullable = false)
    private int skippedCount;

    @Column(nullable = false)
    private int failedCount;

    protected ImportRunCount() {
    }

    ImportRunCount(long runId, ImportStageKey stage, ImportEntity entity) {
        this.runId = runId;
        this.stage = stage;
        this.entity = entity;
    }

    ImportStageKey getStage() {
        return stage;
    }

    ImportEntity getEntity() {
        return entity;
    }

    EntityCounts getCounts() {
        return new EntityCounts(readCount, createdCount, updatedCount, unchangedCount, skippedCount, failedCount);
    }

    void setCounts(EntityCounts counts) {
        readCount = counts.read();
        createdCount = counts.created();
        updatedCount = counts.updated();
        unchangedCount = counts.unchanged();
        skippedCount = counts.skipped();
        failedCount = counts.failed();
    }
}
