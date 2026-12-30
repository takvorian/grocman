package de.tiktak.grocman.masterdata.api;

import de.tiktak.grocman.common.api.UnitRef;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** The prices of a product in a period with their key figures (FM-PR-6, W04.9). */
public record PriceHistoryResponse(
        @Schema(description = "First day of the period; absent: no beginning.") @Nullable LocalDate from,
        @Schema(description = "Last day of the period; absent: no end.") @Nullable LocalDate to,
        @Schema(description = "The unit the prices and key figures are for.") UnitRef unit,
        @Schema(description = "Oldest first, those of one day in the order they were recorded.")
        List<PriceHistoryEntryResponse> entries,
        @Schema(description = "Absent when no entry counts.") @Nullable PriceStatisticsResponse statistics) {

    /** An entry with its price per unit of the history. */
    public record PriceHistoryEntryResponse(ProductPriceResponse entry,
            @Schema(description = "Price per unit of the history. Absent: the entry was recorded in an earlier stock "
                    + "unit without conversion into this unit, or the converted price is too small or too large to be "
                    + "shown. Show it apart with its own pricePerUnit and unit; it does not count.")
            @Nullable BigDecimal price) {
    }

    /** The key figures of the entries that have a price and are not excluded, calculated before prices are rounded. */
    public record PriceStatisticsResponse(Integer count, BigDecimal last, BigDecimal lowest, BigDecimal highest,
            @Schema(description = "Unweighted mean of the prices before they are rounded, rounded "
                    + "to 4 decimal places itself.") BigDecimal mean,
            @Schema(description = "Last price less the first one of the period, rounded once like the mean; 0 for "
                    + "a single entry.")
            BigDecimal change,
            @Schema(description = "The change in percent of the first price, rounded to 2 decimal places; absent when "
                    + "the first price is 0.") @Nullable BigDecimal changePercent) {
    }
}
