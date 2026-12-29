package de.tiktak.grocman.key.api;

import de.tiktak.grocman.common.api.NameLength;
import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.key.domain.KeyType;
import de.tiktak.grocman.key.domain.KeyUsage;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * Body of {@code POST /api/v1/key-types} (W22.3).
 *
 * @param name unique ignoring case and accents, at most 100 characters
 * @param usage {@code BOOKING} or {@code PRODUCT}; fixed after creation
 * @param required bookings of the assigned types must carry a key; {@code false} for {@code PRODUCT}
 * @param bookingTypes booking types without key type so far (see {@code GET /booking-types}), each at most once;
 *     empty for {@code PRODUCT}
 */
public record KeyTypeCreateRequest(@Schema(maxLength = KeyType.NAME_MAX_LENGTH, description = NameLength.RULE)
        @NotNull String name,
        @NotNull KeyUsage usage, @NotNull Boolean required,
        @ArraySchema(uniqueItems = true) @NotNull List<@NotNull BookingType> bookingTypes) {
}
