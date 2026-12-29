package de.tiktak.grocman.common.api;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * What is in stock of a product, wherever an answer shows it (W04.2, FM-QR-2): the same amounts as in its row of the
 * stock overview.
 */
public record ProductStockResponse(
        @Schema(description = "Everything there is of the product, in all states and at all locations, as "
                + "totalAmount of the stock overview; 0: nothing. The stock of child products is not in it.")
        StockAmountResponse stockAmount,
        @Schema(description = "stockAmount by state, fresh first; empty when there is nothing.")
        List<StateAmountResponse> amountsByState) {
}
