package de.tiktak.grocman.masterdata.domain;

/** A record with one of the names it is found by (query result); {@code key} is the comparison key of that name. */
public record NamedKey(Long id, String name, String key, boolean active) {
}
