package de.tiktak.grocman.masterdata.domain;

import org.jspecify.annotations.Nullable;

/**
 * A record and the version the client read, for reordering.
 *
 * @param version the version read; for a store's own product group order the version of the group's position there,
 *     {@code null} when the group had no position yet
 */
public record RecordVersion(long id, @Nullable Long version) {
}
