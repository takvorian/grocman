package de.tiktak.grocman.importing.domain;

/**
 * One of the possible answers to a question.
 *
 * @param choice what is sent as answer
 */
public record ImportChoice(String choice, ImportArgument label) {

    static ImportChoice of(Enum<?> value) {
        return new ImportChoice(value.name(), ImportArgument.label(value));
    }
}
