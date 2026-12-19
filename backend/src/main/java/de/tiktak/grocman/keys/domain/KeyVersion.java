package de.tiktak.grocman.keys.domain;

/** A key and the version the client read, for reordering (W22.2). */
public record KeyVersion(long id, long version) {
}
