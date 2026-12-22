package de.tiktak.grocman.masterdata.domain;

/** Number of uses of a record (query result of the usage counters). */
public record UsageCount(Long id, Long count) {
}
