package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.masterdata.domain.ProductBulkService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Body of {@code PATCH /api/v1/products} (FM-P-7, W06.4): several products changed together, all or nothing.
 *
 * @param products 1 to {@value ProductBulkService#MAX_PRODUCTS} products, each once
 */
public record ProductsPatchRequest(
        @NotNull @Size(min = 1, max = ProductBulkService.MAX_PRODUCTS)
        List<@NotNull @Valid ProductPatchRequest> products) {
}
