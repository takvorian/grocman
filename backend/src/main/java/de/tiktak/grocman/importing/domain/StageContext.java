package de.tiktak.grocman.importing.domain;

/** What a stage needs to know about the run or preview it belongs to. */
record StageContext(ImportBehaviour behaviour, ImportAnswers answers, StageReport report) {
}
