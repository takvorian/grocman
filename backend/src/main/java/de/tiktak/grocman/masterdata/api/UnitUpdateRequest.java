package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.NameLength;
import de.tiktak.grocman.common.validation.StorableText;
import de.tiktak.grocman.masterdata.domain.Unit;
import de.tiktak.grocman.masterdata.domain.UnitKind;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code PUT /api/v1/units/{id}} (W07.1): replaces every field.
 *
 * @param description absent or {@code null} removes it
 * @param active {@code false} retires a unit that is in use
 * @param version the version read; alternatively as {@code If-Match} header (API-C-6)
 */
public record UnitUpdateRequest(
        @Schema(maxLength = Unit.NAME_MAX_LENGTH, description = NameLength.RULE)
        @NotNull String name,
        @Schema(maxLength = Unit.NAME_MAX_LENGTH, description = NameLength.RULE)
        @NotNull String namePlural,
        @Schema(maxLength = Unit.ABBREVIATION_MAX_LENGTH, description = NameLength.RULE)
        @NotNull String abbreviation,
        @NotNull UnitKind kind, @NotNull @Min(Unit.MIN_DECIMALS) @Max(Unit.MAX_DECIMALS) Integer decimals,
        @Nullable @Size(max = Unit.DESCRIPTION_MAX_LENGTH) @StorableText String description, @NotNull Boolean active,
        @Nullable Long version) {
}
