package de.tiktak.grocman.importing.domain;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
 * <p>A row whose {@code stock_id} cannot be read can be the counterpart of anything of its product that is below 0:
 * then neither of them is set off (D86).
 *
 * @param taken what is imported
 * @param contradictions one for every location where something else is imported than Grocy has
 * @param unsure rows of stock of which nobody knows how much of it there is, because of a value that cannot be read
 */
record StockSetOff(List<Taken> taken, List<Contradiction> contradictions, List<GrocyStockRow> unsure) {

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

    /**
     * Rows that are the same stock.
     *
     * @param single the row that is by itself, because it has no {@code stock_id}; else 0
     */
    private record Group(long product, @Nullable String stockId, long single) {

        private static Group of(GrocyStockRow row) {
            return new Group(row.product(), row.stockId(), row.stockId() == null ? row.id() : 0);
        }
    }

    /** @param unsureStock the {@code stock_id} of rows that are missing here, because their product cannot be read */
    static StockSetOff of(List<GrocyStockRow> rows, Set<String> unsureStock) {
        List<Taken> taken = new ArrayList<>();
        List<Contradiction> contradictions = new ArrayList<>();
        List<GrocyStockRow> unsure = new ArrayList<>();
        Set<Long> unclear = productsWithUnclearCounterpart(rows);
        rows.stream().sorted(Comparator.comparingLong(GrocyStockRow::id))
                .collect(Collectors.groupingBy(Group::of, LinkedHashMap::new, Collectors.toList()))
                .values().forEach(group -> {
                    if (isOf(group, unsureStock) || isUnsure(group)
                            || unclear.contains(group.getFirst().product()) && isConcerned(group)) {
                        unsure.addAll(group);
                    } else if (firstBelowZero(group) == null) {
                        group.forEach(row -> taken.add(new Taken(row, row.amount())));
                    } else {
                        settle(group, taken, contradictions);
                    }
                });
        taken.sort(BY_ID);
        return new StockSetOff(taken, contradictions, unsure);
    }

    /** Those with a row that could be any stock, beside one below 0 or of an amount nobody knows. */
    private static Set<Long> productsWithUnclearCounterpart(List<GrocyStockRow> rows) {
        Set<Long> missing = rows.stream().filter(row -> row.amount() == null || row.amount().signum() < 0)
                .map(GrocyStockRow::product).collect(Collectors.toSet());
        return rows.stream().filter(GrocyStockRow::isStockIdUnreadable).map(GrocyStockRow::product)
                .filter(missing::contains).collect(Collectors.toSet());
    }

    private static boolean isConcerned(List<GrocyStockRow> group) {
        return group.getFirst().isStockIdUnreadable() || firstBelowZero(group) != null;
    }

    private static boolean isOf(List<GrocyStockRow> group, Set<String> unsureStock) {
        String stockId = group.getFirst().stockId();
        return stockId != null && unsureStock.contains(stockId);
    }

    /**
     * Without the amount of one row nobody knows what is left of the others; below 0 it also has to be known what else
     * is the same stock, and which of it is at the same location.
     */
    private static boolean isUnsure(List<GrocyStockRow> group) {
        if (group.stream().anyMatch(row -> row.amount() == null)) {
            return true;
        }
        return firstBelowZero(group) != null && (group.getFirst().stockId() == null
                || group.stream().anyMatch(row -> row.location() == 0)
                        && group.stream().anyMatch(row -> row.location() != 0));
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
