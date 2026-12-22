package de.tiktak.grocman.masterdata.domain;

/** What the due date of a product means (FM-P); label {@code common.enum.DueType.<VALUE>}. */
public enum DueType {

    /** "Best before": usually still good afterwards. */
    BEST_BEFORE,
    /** "Use by": not to be eaten afterwards. */
    USE_BY
}
