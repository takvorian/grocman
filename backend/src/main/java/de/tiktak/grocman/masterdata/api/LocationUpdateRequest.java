package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.NameLength;
import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.masterdata.domain.LocationType;
import de.tiktak.grocman.masterdata.domain.NamedRecord;
import de.tiktak.grocman.masterdata.domain.OrderedRecord;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code PUT /api/v1/locations/{id}} (W08.1, W08.2).
 *
 * @param type FM-L-1; changing it does not recalculate due dates of existing stock (W08.2)
 * @param active {@code false} retires a location in use (W08.3)
 * @param version the version read; alternatively as {@code If-Match} header (API-C-6)
 */
public record LocationUpdateRequest(
        @Schema(maxLength = NamedRecord.NAME_MAX_LENGTH, description = NameLength.RULE) @NotNull String name,
        @Nullable @Size(max = OrderedRecord.DESCRIPTION_MAX_LENGTH) @StorableText String description,
        @NotNull LocationType type, @NotNull Boolean active, @Nullable Long version) {
}
