package de.tiktak.grocman.importing.domain;

/** The messages of a run and the hints of a preview; text {@code server.import.message.<CODE>}. */
enum ImportMessageCode {

    /** {0} version of this Grocy, {1} the newest one GrocMan was tested with. */
    GROCY_VERSION_NEWER(ImportMessageLevel.INFO),
    GROCY_CHANGED_WHILE_READING(ImportMessageLevel.WARNING),
    /** {0} name of the record it becomes one with, {1} its number in the source. */
    MERGED_BY_NAME(ImportMessageLevel.INFO),
    /** {0} longest name. */
    NAME_TOO_LONG(ImportMessageLevel.WARNING),
    NAME_NOT_USABLE(ImportMessageLevel.WARNING),
    /** {0} the name, which another record of GrocMan has. */
    NAME_TAKEN(ImportMessageLevel.WARNING),
    PLURAL_NOT_USABLE(ImportMessageLevel.WARNING),
    /** {0} longest description. */
    DESCRIPTION_SHORTENED(ImportMessageLevel.WARNING),
    DESCRIPTION_CHARACTERS_REMOVED(ImportMessageLevel.WARNING),
    /** {0} number of the unit in the source. */
    CONVERSION_UNIT_MISSING(ImportMessageLevel.WARNING),
    CONVERSION_SAME_UNIT(ImportMessageLevel.WARNING),
    CONVERSION_FACTOR_NOT_USABLE(ImportMessageLevel.WARNING),
    /** {0} factor in the source, {1} factor taken over. */
    CONVERSION_ROUNDED(ImportMessageLevel.WARNING),
    /** {0} factor of the source, which is left out, {1} factor of GrocMan, both for the units {2} and {3}. */
    CONVERSION_KEPT(ImportMessageLevel.WARNING),
    /** {0} another factor of the source for the same units, {1} the one taken. */
    CONVERSION_CONTRADICTORY(ImportMessageLevel.WARNING),
    CONVERSION_NOT_CONFIRMED(ImportMessageLevel.INFO),
    /** {0} label of the question. */
    ANSWER_MISSING(ImportMessageLevel.ERROR),
    /** {0} label of the question, {1} the answer. */
    ANSWER_NOT_USABLE(ImportMessageLevel.ERROR),
    /** {0} the abbreviation. */
    ANSWER_ABBREVIATION_TAKEN(ImportMessageLevel.ERROR),
    /** {0} label of the {@link GrocyConnectionStatus}. */
    SOURCE_NOT_READ(ImportMessageLevel.ERROR),
    CHANGED_MEANWHILE(ImportMessageLevel.ERROR),
    UNEXPECTED_FAILURE(ImportMessageLevel.ERROR);

    private final ImportMessageLevel level;

    ImportMessageCode(ImportMessageLevel level) {
        this.level = level;
    }

    ImportMessageLevel level() {
        return level;
    }
}
