package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.masterdata.domain.ProductTransitionService;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Body of {@code POST /api/v1/product-transitions/{id}/copies} (W09.3).
 *
 * @param productIds 1 to {@value ProductTransitionService#MAX_COPIES} products that get the transition
 */
public record TransitionCopyRequest(
        @NotNull @Size(min = 1, max = ProductTransitionService.MAX_COPIES) List<@NotNull Long> productIds) {
}
