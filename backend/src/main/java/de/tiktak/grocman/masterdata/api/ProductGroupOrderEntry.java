package de.tiktak.grocman.masterdata.api;

import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

/**
 * A product group in a new order (FM-L-3).
 *
 * @param version the {@code version} of the group's entry in {@code GET /product-groups/order} as read: for the
 *     default order the group's version, for a store's own order the version of its position there; absent when the
 *     entry had none
 */
public record ProductGroupOrderEntry(@NotNull Long id, @Nullable Long version) {
}
