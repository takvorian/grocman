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
 * Body of {@code POST /api/v1/units} (W07.1).
 *
 * @param name unique ignoring case and accents, at most 100 characters
 * @param namePlural at most 100 characters
 * @param abbreviation unique ignoring case and accents, at most 20 characters
 * @param decimals decimal places shown, 0 to 3
 */
public record UnitCreateRequest(
        @Schema(maxLength = Unit.NAME_MAX_LENGTH, description = NameLength.RULE)
        @NotNull String name,
        @Schema(maxLength = Unit.NAME_MAX_LENGTH, description = NameLength.RULE)
        @NotNull String namePlural,
        @Schema(maxLength = Unit.ABBREVIATION_MAX_LENGTH, description = NameLength.RULE)
        @NotNull String abbreviation,
        @NotNull UnitKind kind, @NotNull @Min(Unit.MIN_DECIMALS) @Max(Unit.MAX_DECIMALS) Integer decimals,
        @Nullable @Size(max = Unit.DESCRIPTION_MAX_LENGTH) @StorableText String description, @NotNull Boolean active) {
}
