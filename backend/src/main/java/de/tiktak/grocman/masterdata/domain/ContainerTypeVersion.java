package de.tiktak.grocman.masterdata.domain;

/** A container type and the version the client read, for reordering (W08.4). */
public record ContainerTypeVersion(long id, long version) {
}
