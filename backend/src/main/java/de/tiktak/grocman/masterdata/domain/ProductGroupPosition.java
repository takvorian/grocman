package de.tiktak.grocman.masterdata.domain;

import org.jspecify.annotations.Nullable;

/**
 * One product group at its place in an order (FM-L-3).
 *
 * @param position 1 for the first group
 * @param version what a new order must send back for this group: for the default order the group's version, for a
 *     store's own order the version of its position there; {@code null} when the group has no position in the
 *     store's own order (the store has none, or the group was created after it was saved)
 */
public record ProductGroupPosition(ProductGroupView group, int position, @Nullable Long version) {
}
