package de.tiktak.grocman.masterdata.api;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * Body of {@code PUT /api/v1/container-types/order} (W08.4, drag to reorder).
 *
 * @param containerTypes every container type exactly once (a repeated one is 400 {@code DUPLICATE}), in the new order,
 *     each with the version read (API-C-6)
 */
public record ContainerTypeOrderRequest(
        @ArraySchema(uniqueItems = true) @NotNull List<@NotNull @Valid ContainerTypeOrderEntry> containerTypes) {
}
