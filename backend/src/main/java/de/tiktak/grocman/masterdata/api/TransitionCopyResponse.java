package de.tiktak.grocman.masterdata.api;

import java.util.List;

/**
 * Answer of {@code POST /api/v1/product-transitions/{id}/copies} (W09.3).
 *
 * @param transitions the new transitions in the order of the products of the request
 */
public record TransitionCopyResponse(List<TransitionResponse> transitions) {
}
