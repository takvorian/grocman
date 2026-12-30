package de.tiktak.grocman.importing.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/**
 * What is really there where Grocy has stock below 0 (FM-IMP-3). When a moved part is moved back, Grocy can take it
 * from the wrong one of the rows with the same {@code stock_id} at that location: the row below 0 is the one that
 * should have stayed, the one above 0 the one that should have gone.
 *
 * <ol>
 *   <li>Rows of one {@code stock_id} at one location that come to more than 0 are one entry with the properties of the
 *   row below 0.</li>
 *   <li>What is missing at a location is taken from the rows of the same {@code stock_id} elsewhere, in the order of
 *   their ids.</li>
 *   <li>A {@code stock_id} that does not come to more than 0 is not there.</li>
 * </ol>
 *
 * @param taken what is imported
 * @param contradictions one for every location where something else is imported than Grocy has
 */
record StockSetOff(List<Taken> taken, List<Contradiction> contradictions) {

    private static final Comparator<Taken> BY_ID = Comparator.comparingLong(part -> part.row().id());

    /** An amount with the row that says everything else about it. */
    record Taken(GrocyStockRow row, BigDecimal amount) {
    }

    /**
     * What is said about a location.
     *
     * @param row the first row below 0 there, or the first of all
     * @param present sum of the rows above 0
     * @param missing sum of the rows below 0
     * @param imported what is taken there
     */
    record Contradiction(GrocyStockRow row, BigDecimal present, BigDecimal missing, BigDecimal imported) {
    }

    private record Group(long product, String stockId) {
    }

    static StockSetOff of(List<GrocyStockRow> rows) {
        List<Taken> taken = new ArrayList<>();
        List<Contradiction> contradictions = new ArrayList<>();
        rows.stream().sorted(Comparator.comparingLong(GrocyStockRow::id))
                .collect(Collectors.groupingBy(row -> new Group(row.product(), row.stockId()), LinkedHashMap::new,
                        Collectors.toList()))
                .values().forEach(group -> {
                    if (firstBelowZero(group) == null) {
                        group.forEach(row -> taken.add(new Taken(row, row.amount())));
                    } else {
                        settle(group, taken, contradictions);
                    }
                });
        taken.sort(BY_ID);
        return new StockSetOff(taken, contradictions);
    }

    private static @Nullable GrocyStockRow firstBelowZero(List<GrocyStockRow> rows) {
        return rows.stream().filter(row -> row.amount().signum() < 0).findFirst().orElse(null);
    }

    private static void settle(List<GrocyStockRow> group, List<Taken> taken, List<Contradiction> contradictions) {
        Map<Long, List<GrocyStockRow>> byLocation = group.stream()
                .collect(Collectors.groupingBy(GrocyStockRow::location, LinkedHashMap::new, Collectors.toList()));
        List<Taken> left = withoutMissing(byLocation);
        taken.addAll(left);
        byLocation.values().forEach(rows -> {
            GrocyStockRow negative = firstBelowZero(rows);
            BigDecimal imported = left.stream().filter(part -> part.row().location() == rows.getFirst().location())
                    .map(Taken::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (negative != null || imported.compareTo(sum(rows)) != 0) {
                contradictions.add(new Contradiction(negative == null ? rows.getFirst() : negative,
                        sum(rows.stream().filter(row -> row.amount().signum() > 0).toList()),
                        sum(rows.stream().filter(row -> row.amount().signum() < 0).toList()), imported));
            }
        });
    }

    /** Nothing when all of it together does not come to more than 0. */
    private static List<Taken> withoutMissing(Map<Long, List<GrocyStockRow>> byLocation) {
        List<Taken> there = new ArrayList<>();
        BigDecimal missing = BigDecimal.ZERO;
        for (List<GrocyStockRow> rows : byLocation.values()) {
            BigDecimal sum = sum(rows);
            GrocyStockRow negative = firstBelowZero(rows);
            if (sum.signum() <= 0) {
                missing = missing.subtract(sum);
            } else if (negative != null) {
                there.add(new Taken(negative, sum));
            } else {
                rows.forEach(row -> there.add(new Taken(row, row.amount())));
            }
        }
        there.sort(BY_ID);
        List<Taken> left = new ArrayList<>();
        for (Taken part : there) {
            BigDecimal set = part.amount().min(missing);
            missing = missing.subtract(set);
            if (part.amount().compareTo(set) > 0) {
                left.add(new Taken(part.row(), part.amount().subtract(set)));
            }
        }
        return left;
    }

    private static BigDecimal sum(List<GrocyStockRow> rows) {
        return rows.stream().map(GrocyStockRow::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
