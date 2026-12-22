package de.tiktak.grocman.masterdata.domain;

import org.jspecify.annotations.Nullable;

/**
 * A storage location as read after the transaction (W08.1).
 *
 * @param uses stock entries, products using it as default or consume location, other uses
 */
public record LocationView(long id, long version, String name, @Nullable String description, LocationType type,
        int sortOrder, boolean active, UseCounts uses) {

    static LocationView of(Location location, UseCounts uses) {
        return new LocationView(location.getId(), location.getVersion(), location.getName(),
                location.getDescription(), location.getType(), location.getSortOrder(), location.isActive(), uses);
    }
}
