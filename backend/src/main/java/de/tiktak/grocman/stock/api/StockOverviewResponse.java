package de.tiktak.grocman.stock.api;

import de.tiktak.grocman.stock.domain.StockStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.util.List;

/** One page of the stock overview (FM-S-5, API-C-4) with the sums and counters of everything that matches. */
public record StockOverviewResponse(List<StockOverviewRowResponse> content, Integer page, Integer size,
        Long totalElements, TotalsResponse totals,
        @Schema(description = "Every status once, for the other filters: as if no status were chosen.")
        List<StatusCountResponse> statusCounts) {

    /** The sums over all pages (W03.6). */
    public record TotalsResponse(
            @Schema(description = "Different products, those without stock that are shown included.") Long products,
            Long entries,
            @Schema(description = "Added up exactly, rounded once to 4 places. An entry without a price of its own "
                    + "counts with the last known price of its product, without one with 0.") BigDecimal value,
            @Schema(description = "How many of the entries count with the last known price of their product: above 0 "
                    + "the value is partly an estimate.") Long entriesAtLastPrice,
            @Schema(description = "How many of the entries count with 0 because no price is known: above 0 the value "
                    + "is incomplete. A price of 0 is a price.") Long entriesWithoutPrice) {
    }

    /** How much there is of a status. */
    public record StatusCountResponse(StockStatus status,
            @Schema(description = "Products for BELOW_MIN and OUT_OF_STOCK, entries for the others. "
                    + "Dishes are never BELOW_MIN or OUT_OF_STOCK.") Long count) {
    }
}
