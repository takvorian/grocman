package de.tiktak.grocman.masterdata.domain;

/** A product with its name (query result); {@code normalizedName} is the comparison key. */
public record ProductNameKey(Long id, String name, String normalizedName) {
}
