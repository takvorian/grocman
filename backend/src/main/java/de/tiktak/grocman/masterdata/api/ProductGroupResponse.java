package de.tiktak.grocman.masterdata.api;

import org.jspecify.annotations.Nullable;

/**
 * A product group (W10.2).
 *
 * @param sortOrder position in the default order, ascending (FM-L-3)
 */
public record ProductGroupResponse(Long id, Long version, String name, @Nullable String description,
        Integer sortOrder, Boolean active, ProductGroupUsageResponse usage) {
}
