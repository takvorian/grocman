package de.tiktak.grocman.masterdata.api;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * Body of {@code PUT /api/v1/stores/order} (W10.1, drag to reorder).
 *
 * @param stores every store exactly once, in the new order, each with the version read
 */
public record StoreOrderRequest(
        @ArraySchema(uniqueItems = true) @NotNull List<@NotNull @Valid RecordOrderEntry> stores) {
}
