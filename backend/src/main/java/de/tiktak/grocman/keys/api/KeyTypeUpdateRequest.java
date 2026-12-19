package de.tiktak.grocman.keys.api;

import de.tiktak.grocman.keys.domain.BookingType;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Body of {@code PUT /api/v1/key-types/{id}} (W22.1, W22.3): everything but the usage, which is fixed.
 *
 * @param bookingTypes the complete new assignment, each at most once; booking types of other key types are refused
 * @param version the version read; alternatively as {@code If-Match} header (API-C-6)
 */
public record KeyTypeUpdateRequest(@NotNull String name, @NotNull Boolean required,
        @ArraySchema(uniqueItems = true) @NotNull List<@NotNull BookingType> bookingTypes, @Nullable Long version) {
}
