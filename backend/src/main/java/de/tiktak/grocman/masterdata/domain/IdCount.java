package de.tiktak.grocman.masterdata.domain;

/** A number of rows per record id, read with a grouped query. */
public record IdCount(long id, long count) {
}
