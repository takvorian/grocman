package de.tiktak.grocman.importing.domain;

/**
 * What a stage needs to know about the run or preview it belongs to.
 *
 * @param handover what the stages before it have left
 * @param origins collects where the records came from; written once at the end of the stage
 */
record StageContext(ImportBehaviour behaviour, ImportAnswers answers, StageReport report,
        StageHandover handover, NewOrigins origins) {

    StageContext(ImportBehaviour behaviour, ImportAnswers answers, StageReport report,
            StageHandover handover) {
        this(behaviour, answers, report, handover, new NewOrigins());
    }
}
