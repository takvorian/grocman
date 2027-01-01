package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/** A stage of a run (FM-IMP-2). */
@Entity
public class ImportRunStage extends BaseEntity {

    @Column(nullable = false, updatable = false)
    private long runId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private ImportStageKey stage;

    @Column(nullable = false, updatable = false)
    private int stagePosition;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ImportStageStatus status;

    protected ImportRunStage() {
    }

    ImportRunStage(long runId, ImportStageKey stage, int stagePosition) {
        this.runId = runId;
        this.stage = stage;
        this.stagePosition = stagePosition;
        this.status = ImportStageStatus.PENDING;
    }

    ImportStageKey getStage() {
        return stage;
    }

    ImportStageStatus getStatus() {
        return status;
    }

    void setStatus(ImportStageStatus status) {
        this.status = status;
    }
}
