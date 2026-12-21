package de.tiktak.grocman.masterdata.domain;

import org.jspecify.annotations.Nullable;

/**
 * A product group as read after the transaction (W10.2).
 *
 * @param sortOrder position in the default order (FM-L-3)
 * @param uses products and other uses
 */
public record ProductGroupView(long id, long version, String name, @Nullable String description, int sortOrder,
        boolean active, UseCounts uses) {

    static ProductGroupView of(ProductGroup group, UseCounts uses) {
        return new ProductGroupView(group.getId(), group.getVersion(), group.getName(), group.getDescription(),
                group.getSortOrder(), group.isActive(), uses);
    }
}
