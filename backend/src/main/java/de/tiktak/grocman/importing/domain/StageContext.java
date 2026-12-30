package de.tiktak.grocman.importing.domain;

/**
 * What a stage needs to know about the run or preview it belongs to.
 *
 * @param origins collects where the records came from; written once at the end of the stage
 */
record StageContext(ImportBehaviour behaviour, ImportAnswers answers, StageReport report, NewOrigins origins) {

    StageContext(ImportBehaviour behaviour, ImportAnswers answers, StageReport report) {
        this(behaviour, answers, report, new NewOrigins());
    }
}
