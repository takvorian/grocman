package de.tiktak.grocman.masterdata.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * The prices of a product in a period (FM-PR-6).
 *
 * @param from first day; {@code null}: from the first entry on
 * @param to last day; {@code null}: no end
 * @param unit the unit the prices are shown for
 * @param entries oldest first, those of one day in the order they were recorded
 * @param statistics {@code null} when no entry counts
 */
public record PriceHistory(@Nullable LocalDate from, @Nullable LocalDate to, UnitSummary unit, List<Entry> entries,
        @Nullable PriceStatistics statistics) {

    public PriceHistory {
        entries = List.copyOf(entries);
    }

    /**
     * An entry with its price per unit of the history.
     *
     * @param price {@code null}: it was recorded in an earlier stock unit without conversion, or the converted price is
     *     too small or too large to be shown; the entry stands apart and does not count
     */
    public record Entry(ProductPriceView recorded, @Nullable BigDecimal price) {

        /** FM-PR-4, FM-PR-6: outliers and prices of units that cannot be compared count for no key figure. */
        boolean counts() {
            return price != null && !recorded.excluded();
        }
    }
}
