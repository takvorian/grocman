package de.tiktak.grocman.importing.domain;

/**
 * A record of GrocMan as it is before the import.
 *
 * @param draft its values in the form its service saves
 */
record StoredRecord<D>(long id, long version, String name, D draft) {
}
