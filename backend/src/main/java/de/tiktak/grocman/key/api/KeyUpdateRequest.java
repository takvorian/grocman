package de.tiktak.grocman.key.api;

import de.tiktak.grocman.common.api.NameLength;
import de.tiktak.grocman.key.domain.BookingKey;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code PUT /api/v1/key-types/{keyTypeId}/keys/{id}} (W22.2).
 *
 * @param color {@code #RRGGBB}, stored in upper case
 * @param isDefault the default of the key type; replaces the previous default (FM-K-3); only for an active key
 * @param active {@code false} retires a key that is in use (FM-K-3)
 * @param version the version read; alternatively as {@code If-Match} header (API-C-6)
 */
public record KeyUpdateRequest(@Schema(maxLength = BookingKey.NAME_MAX_LENGTH, description = NameLength.RULE)
        @NotNull String name,
        @NotNull @Pattern(regexp = BookingKey.COLOR_PATTERN) String color, @NotNull Boolean isDefault,
        @NotNull Boolean active, @Nullable Long version) {
}
