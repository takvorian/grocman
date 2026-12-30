package de.tiktak.grocman.importing.domain;

/**
 * The questions the source cannot answer (W26.3): text {@code server.import.question.<CODE>}, short label
 * {@code server.import.questionLabel.<CODE>}.
 */
enum ImportQuestionCode {

    LOCATION_TYPE,
    UNIT_KIND,
    UNIT_ABBREVIATION,
    UNIT_DECIMALS,
    UNIT_PLURAL,
    /** A factor of 1 between two different units: {0} and {1}. */
    CONVERSION_OF_ONE;

    ImportArgument label() {
        return ImportArgument.key("server.import.questionLabel." + name());
    }
}
