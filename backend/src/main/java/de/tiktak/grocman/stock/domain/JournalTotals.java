package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.UnitSummary;
import java.math.BigDecimal;
import java.util.List;

/** The sums of the journal over everything a filter finds (FM-BK-18, W21.1). */
public record JournalTotals(Total receipts, Total consumption, Total spoilage) {

    /**
     * One of the sums; amounts and value are positive.
     *
     * @param amounts one per stock unit, by the name of the unit; amounts of different units are never added
     * @param value of the rows that have a price, rounded once
     * @param rowsWithoutPrice how many rows the value misses; above 0 it is incomplete
     */
    public record Total(List<UnitAmount> amounts, BigDecimal value, long rowsWithoutPrice) {
    }

    /** An amount in a stock unit. */
    public record UnitAmount(BigDecimal amount, UnitSummary unit) {
    }
}
