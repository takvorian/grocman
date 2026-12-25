package de.tiktak.grocman.masterdata.domain;

/** What a state transition does to the due date of the stock entry (FM-ST-1, FM-ST-4). */
public enum TransitionDueMode {
    /** The due date stays; there are no due days. */
    KEEP,
    /** Today plus the due days. */
    REPLACE,
    /** The earlier one of the old due date and today plus the due days. */
    EARLIEST
}
