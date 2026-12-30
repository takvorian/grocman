package de.tiktak.grocman.importing.domain;

/**
 * What a stage needs to know about the run or preview it belongs to.
 *
 * @param preview nothing is carried out: the transaction is read-only, and what stages before it create is only planned
 * @param handover what the stages before it have left
 * @param origins collects where the records came from; written once at the end of the stage
 */
record StageContext(boolean preview, ImportBehaviour behaviour, ImportAnswers answers, StageReport report,
        StageHandover handover, NewOrigins origins) {

    StageContext(boolean preview, ImportBehaviour behaviour, ImportAnswers answers, StageReport report,
            StageHandover handover) {
        this(preview, behaviour, answers, report, handover, new NewOrigins());
    }
}
