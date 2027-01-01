package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.common.text.UniqueNames;
import org.jspecify.annotations.Nullable;

/**
 * A record of GrocMan as it is before the import.
 *
 * @param key its name as GrocMan compares it
 * @param otherKey a second one it is recognised by (the abbreviation of a unit), if any
 * @param draft its values in the form its service saves
 */
record StoredRecord<D>(long id, long version, String key, String name, @Nullable String otherKey, D draft) {

    StoredRecord(long id, long version, String name, D draft) {
        this(id, version, UniqueNames.comparisonKey(name), name, null, draft);
    }

    StoredRecord<D> recognisedBy(String otherName) {
        return new StoredRecord<>(id, version, key, name, UniqueNames.comparisonKey(otherName), draft);
    }

    boolean isCalled(String someKey) {
        return key.equals(someKey) || someKey.equals(otherKey);
    }
}
