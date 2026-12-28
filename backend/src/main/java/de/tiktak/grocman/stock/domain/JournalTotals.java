package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.UnitSummary;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The sums of the journal over everything a filter finds (FM-BK-18, W21.1).
 *
 * @param corrections by how much the amounts of existing entries were set right
 */
public record JournalTotals(Total receipts, Total consumption, Total spoilage, Corrections corrections) {

    /** Up and down apart, so that they do not cancel each other out unnoticed. */
    public record Corrections(Total increase, Total decrease) {
    }

    /**
     * One of the sums; amounts and value are positive.
     *
     * @param amounts one per stock unit, by the name of the unit; amounts of different units are never added
     * @param value of the rows that have a price, rounded once
     * @param rowsWithoutPrice how many rows the value misses; above 0 it is incomplete
     */
    public record Total(List<UnitAmount> amounts, BigDecimal value, long rowsWithoutPrice) {
    }

    /** The amounts of the sums, positive, one per stock unit, by the name of the unit. */
    static List<UnitAmount> byUnit(List<JournalSum> sums, Map<Long, UnitSummary> units) {
        Map<Long, BigDecimal> amounts = sums.stream().collect(Collectors.groupingBy(JournalSum::unitId,
                Collectors.reducing(BigDecimal.ZERO, JournalSum::amount, BigDecimal::add)));
        return amounts.entrySet().stream().map(sum -> new UnitAmount(sum.getValue().abs(), units.get(sum.getKey())))
                .sorted(Comparator.comparing((UnitAmount sum) -> sum.unit().name())
                        .thenComparing(sum -> sum.unit().id())).toList();
    }

    /** An amount in a stock unit. */
    public record UnitAmount(BigDecimal amount, UnitSummary unit) {
    }
}
