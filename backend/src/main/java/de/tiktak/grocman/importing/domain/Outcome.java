package de.tiktak.grocman.importing.domain;

/** What an import does with one record. */
enum Outcome {
    CREATED, UPDATED, UNCHANGED, SKIPPED
}
