package de.tiktak.grocman.importing.domain;

import java.util.function.Supplier;

/**
 * One step of a stage: a preview counts it, a run also carries it out, in the order of the plan.
 *
 * @param outcome what is planned
 * @param action saves the record and where it came from, and tells what has become of it: the rules of GrocMan can
 *     refuse what was planned
 */
record PlannedChange(ImportEntity entity, Outcome outcome, Supplier<Outcome> action) {

    /** One that always ends as planned. */
    static PlannedChange of(ImportEntity entity, Outcome outcome, Runnable action) {
        return new PlannedChange(entity, outcome, () -> {
            action.run();
            return outcome;
        });
    }

    /** Nothing happens. */
    static PlannedChange none(ImportEntity entity, Outcome outcome) {
        return new PlannedChange(entity, outcome, () -> outcome);
    }

    static PlannedChange skipped(ImportEntity entity) {
        return none(entity, Outcome.SKIPPED);
    }
}
