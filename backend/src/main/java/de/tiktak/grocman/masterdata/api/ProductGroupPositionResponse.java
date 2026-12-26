package de.tiktak.grocman.masterdata.api;

import org.jspecify.annotations.Nullable;

/**
 * A product group at its place in an order (FM-L-3).
 *
 * @param position 1 for the first group
 * @param version to send back in {@code PUT /product-groups/order}: for the default order the group's version, for a
 *     store's own order the version of the group's position there; absent when the group has no position in the
 *     store's own order yet (no own order, or the group was created after it was saved)
 */
public record ProductGroupPositionResponse(Integer position, @Nullable Long version,
        ProductGroupResponse productGroup) {
}
