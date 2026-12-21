package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.validation.Colors;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * Body of {@code POST /api/v1/states} (W09.1).
 *
 * @param name unique ignoring case and accents, at most 100 characters, e.g. "cooked"
 * @param color {@code #RRGGBB}, stored in upper case
 */
public record StateCreateRequest(@NotNull String name, @NotNull @Pattern(regexp = Colors.PATTERN) String color,
        @NotNull Boolean active) {
}
