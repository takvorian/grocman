package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.masterdata.domain.LocationType;
import org.jspecify.annotations.Nullable;

/**
 * A storage location (W08.1).
 *
 * @param type FM-L-1, labelled {@code common.enum.LocationType.<VALUE>}
 * @param sortOrder position in the list, ascending
 */
public record LocationResponse(Long id, Long version, String name, @Nullable String description, LocationType type,
        Integer sortOrder, Boolean active, LocationUsageResponse usage) {
}
