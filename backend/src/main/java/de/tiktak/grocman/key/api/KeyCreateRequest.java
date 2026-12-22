package de.tiktak.grocman.key.api;

import de.tiktak.grocman.common.api.NameLength;
import de.tiktak.grocman.key.domain.BookingKey;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/**
 * Body of {@code POST /api/v1/key-types/{keyTypeId}/keys} (W22.2): the key is added at the end of the order.
 *
 * @param name unique within the key type ignoring case and accents, at most 100 characters
 * @param color {@code #RRGGBB}, stored in upper case
 * @param isDefault the default of the key type; replaces the previous default (FM-K-3); only for an active key
 */
public record KeyCreateRequest(@Schema(maxLength = BookingKey.NAME_MAX_LENGTH, description = NameLength.RULE)
        @NotNull String name,
        @NotNull @Pattern(regexp = BookingKey.COLOR_PATTERN) String color, @NotNull Boolean isDefault,
        @NotNull Boolean active) {
}
