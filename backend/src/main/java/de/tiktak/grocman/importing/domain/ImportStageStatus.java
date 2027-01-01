package de.tiktak.grocman.importing.domain;

/** What became of a stage of a run. */
public enum ImportStageStatus {

    /** Not begun yet. */
    PENDING,
    RUNNING,
    /** Everything it changed is saved. */
    COMPLETED,
    /** Nothing it changed is saved. */
    FAILED,
    /** A stage before it failed. */
    NOT_RUN,
    /** The application ended meanwhile; nothing it changed is saved. */
    INTERRUPTED
}
