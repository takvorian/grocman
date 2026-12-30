package de.tiktak.grocman.importing.domain;

/** What happens to records that an earlier run imported (FM-IMP-1). */
public enum ImportBehaviour {

    /** What the source knows overwrites what GrocMan has; the rest stays. */
    UPDATE,
    /** They stay as they are; only new records are added. */
    SKIP
}
