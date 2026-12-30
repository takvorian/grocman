package de.tiktak.grocman.importing.domain;

/**
 * One step of a stage: a preview counts it, a run also carries it out, in the order of the plan.
 *
 * @param action saves the record and where it came from; nothing for a record that is left out
 */
record PlannedChange(ImportEntity entity, Outcome outcome, Runnable action) {

    static PlannedChange skipped(ImportEntity entity) {
        return new PlannedChange(entity, Outcome.SKIPPED, () -> { });
    }
}
