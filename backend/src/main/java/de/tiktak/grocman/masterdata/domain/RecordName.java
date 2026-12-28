package de.tiktak.grocman.masterdata.domain;

/**
 * A record as a script names it (API-SCRIPT-2): by its name, a unit also by its abbreviation.
 *
 * @param field the request field the name came from, for the field error
 * @param name not blank
 */
public record RecordName(RecordKind kind, String field, String name) {
}
