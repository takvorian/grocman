package de.tiktak.grocman.stock.domain;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

/**
 * What the filter of the overview leaves (FM-S-5, W03.5), and how often each status occurs in it.
 *
 * <p>Filters on entries choose the entries of a product; a product without any left is not shown. A status of a product
 * is one of all its entries as well. A product without stock is shown only when the filter names a status it has.
 */
final class StockSelection {

    private final StockOverviewFilter filter;
    /** What the other filters leave, before the status is looked at. */
    private final List<Part> candidates;

    /**
     * A product and those of its entries that are shown.
     *
     * @param entries empty: there is nothing of it
     */
    record Part(AssessedProduct product, List<AssessedEntry> entries) {
    }

    /** @param products those that match the filters on products */
    StockSelection(List<AssessedProduct> products, StockOverviewFilter filter) {
        this.filter = filter;
        this.candidates = products.stream().map(this::candidate).filter(Objects::nonNull).toList();
    }

    private @Nullable Part candidate(AssessedProduct product) {
        List<AssessedEntry> entries = product.entries().stream().filter(entry -> filter.matches(entry.entry()))
                .toList();
        boolean withoutStock = product.entries().isEmpty() && !filter.concernsEntries();
        return entries.isEmpty() && !withoutStock ? null : new Part(product, entries);
    }

    List<Part> parts() {
        return candidates.stream().map(this::withStatus).filter(Objects::nonNull).toList();
    }

    private @Nullable Part withStatus(Part part) {
        if (hasAny(part.product().statuses())) {
            return part;
        }
        List<AssessedEntry> entries = filter.statuses().isEmpty() ? part.entries()
                : part.entries().stream().filter(entry -> hasAny(entry.statuses())).toList();
        return entries.isEmpty() ? null : new Part(part.product(), entries);
    }

    private boolean hasAny(Set<StockStatus> statuses) {
        return !Collections.disjoint(statuses, filter.statuses());
    }

    /**
     * For every status, how much there is of it whatever statuses the filter names: products of a status of products,
     * entries of the others.
     */
    Map<StockStatus, Long> counts() {
        Map<StockStatus, Long> counts = new EnumMap<>(StockStatus.class);
        for (StockStatus status : StockStatus.values()) {
            counts.put(status, status.isOfProduct() ? count(part -> part.product().statuses().contains(status))
                    : candidates.stream().flatMap(part -> part.entries().stream())
                            .filter(entry -> entry.statuses().contains(status)).count());
        }
        return counts;
    }

    private long count(Predicate<Part> condition) {
        return candidates.stream().filter(condition).count();
    }
}
