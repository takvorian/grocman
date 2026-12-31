package de.tiktak.grocman.importing.domain;

/**
 * Thrown by a change of a stage that found out something its plan has to know from the beginning: what the stage has
 * changed is rolled back, and it is planned and carried out again from what was read. Every repetition has to know
 * more than the one before, so that there is an end. Not for a stage that saves every record in a transaction of its
 * own ({@link ImportStageKey}): what it has saved is not rolled back.
 */
@SuppressWarnings("serial") // never written anywhere
final class StageRepetition extends RuntimeException {

    StageRepetition(Throwable cause) {
        super("The stage is to be done again", cause);
    }
}
