package de.tiktak.grocman.stock.api;

import io.swagger.v3.oas.annotations.media.Schema;

/** The counters of the start page about the stock (W02.1). */
public record StockSummaryResponse(@Schema(description = "Entries.") Long expired,
        @Schema(description = "Entries; none that has expired.") Long expiring,
        @Schema(description = "Entries.") Long toChill,
        @Schema(description = "Products.") Long belowMinimum) {
}
