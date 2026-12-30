package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import org.jspecify.annotations.Nullable;

/** A message of the log of a run (FM-IMP-5): code and arguments, never a finished text. */
@Entity
public class ImportRunMessage extends BaseEntity {

    @Column(nullable = false, updatable = false)
    private long runId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private ImportMessageLevel messageLevel;

    @Enumerated(EnumType.STRING)
    @Column(updatable = false)
    private @Nullable ImportEntity entity;

    @Column(updatable = false)
    private @Nullable String externalId;

    @Column(updatable = false)
    private @Nullable String recordName;

    @Column(nullable = false, updatable = false)
    private String code;

    /** A JSON list of {@link ImportArgument}. */
    @Column(nullable = false, updatable = false)
    private String arguments;

    @Column(updatable = false)
    private @Nullable String questionKey;

    protected ImportRunMessage() {
    }

    ImportRunMessage(long runId, ImportNotice notice, String arguments) {
        this.runId = runId;
        this.messageLevel = notice.level();
        this.entity = notice.entity();
        this.externalId = notice.externalId();
        this.recordName = notice.recordName();
        this.code = notice.code();
        this.arguments = arguments;
        this.questionKey = notice.questionKey();
    }

    ImportMessageLevel getMessageLevel() {
        return messageLevel;
    }

    @Nullable ImportEntity getEntity() {
        return entity;
    }

    @Nullable String getExternalId() {
        return externalId;
    }

    @Nullable String getRecordName() {
        return recordName;
    }

    String getCode() {
        return code;
    }

    @Nullable String getQuestionKey() {
        return questionKey;
    }

    String getArguments() {
        return arguments;
    }
}
