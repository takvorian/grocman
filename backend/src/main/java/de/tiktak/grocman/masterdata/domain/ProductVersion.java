package de.tiktak.grocman.masterdata.domain;

/** The version a product has in the database (query result), whatever the session holds. */
public record ProductVersion(Long id, Long version) {
}
