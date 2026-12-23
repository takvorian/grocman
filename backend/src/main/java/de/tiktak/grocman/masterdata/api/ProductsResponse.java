package de.tiktak.grocman.masterdata.api;

import java.util.List;

/**
 * Answer of {@code PATCH /api/v1/products} (FM-P-7).
 *
 * @param products the products in the order of the request with their new versions, without nutrition warnings
 */
public record ProductsResponse(List<ProductResponse> products) {
}
