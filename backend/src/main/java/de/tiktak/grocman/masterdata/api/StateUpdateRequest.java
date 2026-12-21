package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.validation.Colors;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code PUT /api/v1/states/{id}} (W09.1).
 *
 * @param color {@code #RRGGBB}, stored in upper case
 * @param active {@code false} retires a state in use
 * @param version the version read; alternatively as {@code If-Match} header (API-C-6)
 */
public record StateUpdateRequest(@NotNull String name, @NotNull @Pattern(regexp = Colors.PATTERN) String color,
        @NotNull Boolean active, @Nullable Long version) {
}
