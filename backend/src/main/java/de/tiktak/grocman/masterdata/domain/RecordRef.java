package de.tiktak.grocman.masterdata.domain;

/** A reference to another master record: id and name (API-C-8). */
public record RecordRef(long id, String name) {

    public static RecordRef of(NamedRecord record) {
        return new RecordRef(record.getId(), record.getName());
    }
}
