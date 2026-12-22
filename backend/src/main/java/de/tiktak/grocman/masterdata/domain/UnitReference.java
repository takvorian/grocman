package de.tiktak.grocman.masterdata.domain;

/**
 * A unit as the API names it (API-C-9): its id, when the value consists only of the digits 0 to 9, otherwise its
 * abbreviation, compared by comparison key (case, accents and compatibility forms ignored, like the uniqueness).
 * White space around either is ignored.
 *
 * @param field the request field the value came from, for the field error
 */
public record UnitReference(String field, String value) {
}
