package de.tiktak.grocman.stock.domain;

/** What the preview of a correction points out; it refuses nothing. */
public enum CorrectionWarning {
    /** The amount becomes 0: the entry is closed, and only a reversal opens it again (FM-S-2). */
    CLOSES_ENTRY,
    /** The due date changes, but the day to chill from does not follow it (FM-CH-1). */
    CHILL_DATE_KEPT
}
