package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/** A run of an import (FM-IMP-5); the user who started it is {@code created_by}. */
@Entity
public class ImportRun extends BaseEntity {

    /** Value of {@code running_key} while the run is running: the unique constraint allows one. */
    static final String RUNNING = "RUNNING";
    private static final String SEPARATOR = ",";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private ImportSource source;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ImportRunStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private ImportBehaviour behaviour;

    @Column(nullable = false, updatable = false)
    private String scopes;

    private @Nullable String sourceVersion;

    @Column(updatable = false)
    private @Nullable String sourceAddress;

    @Column(nullable = false)
    private boolean originsCurrent;

    @Column(nullable = false)
    private boolean originsMixed;

    @Column(nullable = false, updatable = false)
    private Instant startedAt;

    private @Nullable Instant finishedAt;

    private @Nullable String runningKey;

    @Column(nullable = false)
    private int warnings;

    @Column(nullable = false)
    private int errors;

    protected ImportRun() {
    }

    ImportRun(ImportSource source, Collection<ImportScope> scopes, ImportBehaviour behaviour, String sourceVersion,
            String sourceAddress, Instant now) {
        this.source = source;
        this.scopes = scopes.stream().distinct().sorted().map(Enum::name).collect(Collectors.joining(SEPARATOR));
        this.behaviour = behaviour;
        this.sourceVersion = sourceVersion;
        this.sourceAddress = sourceAddress;
        this.startedAt = now;
        this.status = ImportRunStatus.RUNNING;
        this.runningKey = RUNNING;
    }

    ImportSource getSource() {
        return source;
    }

    ImportRunStatus getStatus() {
        return status;
    }

    ImportBehaviour getBehaviour() {
        return behaviour;
    }

    Set<ImportScope> getScopes() {
        return Arrays.stream(scopes.split(SEPARATOR)).map(ImportScope::valueOf)
                .collect(Collectors.toCollection(() -> EnumSet.noneOf(ImportScope.class)));
    }

    @Nullable String getSourceVersion() {
        return sourceVersion;
    }

    /** Where it read from, without any user information. */
    @Nullable String getSourceAddress() {
        return sourceAddress;
    }

    /** The numbers of the records known are those of its address. */
    void setOriginsCurrent() {
        originsCurrent = true;
        originsMixed = false;
    }

    /** It adds records of its address to those known from another one. */
    void setOriginsMixed() {
        originsMixed = true;
    }

    boolean isOriginsMixed() {
        return originsMixed;
    }

    Instant getStartedAt() {
        return startedAt;
    }

    @Nullable Instant getFinishedAt() {
        return finishedAt;
    }

    int getWarnings() {
        return warnings;
    }

    int getErrors() {
        return errors;
    }

    void addMessage(ImportMessageLevel level) {
        switch (level) {
            case WARNING -> warnings++;
            case ERROR -> errors++;
            case INFO -> { }
        }
    }

    /**
     * Completed or failed, by what its stages became. Only the master data look at every record again, so only with
     * them a completed run says that the records known are those of its address (FM-IMP-1).
     */
    void finish(boolean failed, Instant now) {
        if (!failed && getScopes().contains(ImportScope.MASTER_DATA)) {
            setOriginsCurrent();
        }
        end(failed ? ImportRunStatus.FAILED
                : warnings > 0 ? ImportRunStatus.COMPLETED_WITH_WARNINGS : ImportRunStatus.COMPLETED, now);
    }

    void interrupt(Instant now) {
        end(ImportRunStatus.INTERRUPTED, now);
    }

    private void end(ImportRunStatus result, Instant now) {
        status = result;
        finishedAt = now;
        runningKey = null;
    }
}
