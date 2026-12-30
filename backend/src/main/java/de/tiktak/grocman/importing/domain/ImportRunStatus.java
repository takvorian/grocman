package de.tiktak.grocman.importing.domain;

/** What became of a run (FM-IMP-5). */
public enum ImportRunStatus {

    RUNNING,
    COMPLETED,
    COMPLETED_WITH_WARNINGS,
    /** A stage failed; the stages completed before it stay. */
    FAILED,
    /** The application ended meanwhile; completed stages stay. */
    INTERRUPTED
}
