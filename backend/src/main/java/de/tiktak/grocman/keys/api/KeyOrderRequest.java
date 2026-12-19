package de.tiktak.grocman.keys.api;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * Body of {@code PUT /api/v1/key-types/{keyTypeId}/keys/order} (W22.2, drag to reorder).
 *
 * @param keys every key of the key type exactly once (a repeated key is 400 {@code DUPLICATE}), in the new order,
 *     each with the version read (API-C-6)
 */
public record KeyOrderRequest(
        @ArraySchema(uniqueItems = true) @NotNull List<@NotNull @Valid KeyOrderEntry> keys) {
}
