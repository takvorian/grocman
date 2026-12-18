package de.tiktak.grocman.keys.api;

import de.tiktak.grocman.keys.domain.BookingKey;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * Body of {@code POST /api/v1/key-types/{keyTypeId}/keys} (W22.2): the key is added at the end of the order.
 *
 * @param name unique within the key type ignoring case and accents, at most 100 characters
 * @param color {@code #RRGGBB}, stored in upper case
 * @param isDefault the default of the key type; replaces the previous default (FM-K-3); only for an active key
 */
public record KeyCreateRequest(@NotNull String name,
        @NotNull @Pattern(regexp = BookingKey.COLOR_PATTERN) String color, @NotNull Boolean isDefault,
        @NotNull Boolean active) {
}
