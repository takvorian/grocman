package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.masterdata.domain.LocationType;
import de.tiktak.grocman.masterdata.domain.OrderedRecord;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code POST /api/v1/locations} (W08.1): the location is added at the end of the order.
 *
 * @param name unique ignoring case and accents, at most 100 characters
 * @param description optional; blank is stored as none
 * @param type FM-L-1
 */
public record LocationCreateRequest(@NotNull String name,
        @Nullable @Size(max = OrderedRecord.DESCRIPTION_MAX_LENGTH) @StorableText String description,
        @NotNull LocationType type, @NotNull Boolean active) {
}
