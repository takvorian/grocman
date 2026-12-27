package de.tiktak.grocman.stock.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * A row before it is read in full: a product with several entries, with one, or with none.
 *
 * @param entries by due date, those without one last
 * @param value of the entries, not rounded for display
 */
record OverviewRow(AssessedProduct product, List<AssessedEntry> entries, BigDecimal value) {

    static final String PRODUCT = "product";
    static final String DUE_DATE = "dueDate";

    private static final Comparator<AssessedEntry> BY_DUE_DATE = Comparator
            .comparing((AssessedEntry entry) -> entry.entry().dueDate(), Comparator.nullsLast(
                    Comparator.naturalOrder())).thenComparing(entry -> entry.entry().id());

    /** What the sort properties of the API compare; names compare by comparison key (D11). */
    private static final Map<String, Function<OverviewRow, @Nullable Comparable<?>>> SORT_KEYS = Map.of(
            PRODUCT, row -> row.product().product().nameKey(),
            "productGroup", row -> row.product().product().groupKey(),
            "location", row -> row.first(entry -> entry.entry().locationKey()),
            "amount", OverviewRow::amount,
            DUE_DATE, OverviewRow::dueDate,
            "chillFrom", OverviewRow::chillFrom,
            "value", OverviewRow::value,
            "id", row -> row.product().product().id());

    static OverviewRow of(StockSelection.Part part, List<AssessedEntry> entries, Map<Long, BigDecimal> values) {
        return new OverviewRow(part.product(), entries.stream().sorted(BY_DUE_DATE).toList(), entries.stream()
                .map(entry -> values.get(entry.entry().id())).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    BigDecimal amount() {
        return entries.stream().map(entry -> entry.entry().amount()).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @Nullable LocalDate dueDate() {
        return first(entry -> entry.entry().dueDate());
    }

    /** Only of entries that are not cooled: for the others there is nothing left to do (FM-CH-3). */
    @Nullable LocalDate chillFrom() {
        return first(entry -> StatusRules.isUncooled(entry.entry()) ? entry.entry().chillFrom() : null);
    }

    private <T extends Comparable<? super T>> @Nullable T first(Function<AssessedEntry, @Nullable T> key) {
        return entries.stream().map(key).filter(Objects::nonNull).min(Comparator.naturalOrder()).orElse(null);
    }

    private long firstEntryId() {
        return entries.isEmpty() ? 0 : entries.getFirst().entry().id();
    }

    /**
     * One page; rows without a value of a sort property come last, equal ones in the order of the ids of the products,
     * and the entries of one product by due date.
     */
    static Page<OverviewRow> page(List<OverviewRow> rows, Pageable pageable) {
        List<OverviewRow> sorted = rows.stream().sorted(order(pageable.getSort())).toList();
        List<OverviewRow> content = pageable.isUnpaged() ? sorted
                : sorted.stream().skip(pageable.getOffset()).limit(pageable.getPageSize()).toList();
        return new PageImpl<>(content, pageable, rows.size());
    }

    private static Comparator<OverviewRow> order(Sort sort) {
        Comparator<OverviewRow> order = (_, _) -> 0;
        for (Sort.Order property : sort) {
            order = order.thenComparing(SORT_KEYS.get(property.getProperty()), Comparator.nullsLast(
                    direction(property)));
        }
        return order.thenComparing(OverviewRow::dueDate, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(OverviewRow::firstEntryId);
    }

    /** Both values are of the same sort property, so they compare with each other. */
    @SuppressWarnings("unchecked")
    private static Comparator<Comparable<?>> direction(Sort.Order property) {
        Comparator<Comparable<?>> ascending = (one, other) -> ((Comparable<Object>) one).compareTo(other);
        return property.isAscending() ? ascending : ascending.reversed();
    }
}
