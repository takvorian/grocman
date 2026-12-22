package de.tiktak.grocman.masterdata.api;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;

/**
 * Body of {@code PUT /api/v1/product-groups/order} (FM-L-3, W10.3: saved when a group is dropped).
 *
 * @param productGroups every product group, active or not, exactly once, in the new order
 */
public record ProductGroupOrderRequest(
        @ArraySchema(uniqueItems = true) @NotNull List<@NotNull @Valid ProductGroupOrderEntry> productGroups) {
}
