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
    CONVERSION_OF_ONE,
    /** The same question when GrocMan calls one of the units otherwise: {2} and {3} are its names. */
    CONVERSION_OF_ONE_OTHER_NAMES,
    /** Where stock is whose location is gone, once for all of it: {0} number of rows. */
    STOCK_LOCATION;

    /** The question this one is another wording of: an answer to one of them counts for the other. */
    ImportQuestionCode question() {
        return this == CONVERSION_OF_ONE_OTHER_NAMES ? CONVERSION_OF_ONE : this;
    }

    ImportArgument label() {
        return ImportArgument.key("server.import.questionLabel." + question().name());
    }
}
