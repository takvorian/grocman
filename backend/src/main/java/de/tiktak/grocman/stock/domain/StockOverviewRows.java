package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.KeyTag;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.stock.persistence.StockOverviewRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Reads the rows of a page of the overview in full: every kind of record with one query for all rows. */
@Component
class StockOverviewRows {

    /** Fresh first, then by name (D11). */
    private static final Comparator<StockOverviewRow.StateAmount> BY_STATE = Comparator.comparing(
            StockOverviewRow.StateAmount::state, Comparator.nullsFirst(Comparator.comparing(
                    (StateView state) -> UniqueNames.comparisonKey(state.name()))));

    private final StockOverviewRepository repository;
    private final StockedEntryViews entryViews;
    private final StockAmounts amounts;
    private final BookingKeyService keys;

    StockOverviewRows(StockOverviewRepository repository, StockedEntryViews entryViews, StockAmounts amounts,
            BookingKeyService keys) {
        this.repository = repository;
        this.entryViews = entryViews;
        this.amounts = amounts;
        this.keys = keys;
    }

    /** What all rows refer to. */
    private record Read(Map<Long, Product> products, List<KeyTag> tags, Iterator<StockedEntryView> entries,
            Iterator<StockAmount> amounts) {
    }

    /**
     * One row each, in their order.
     *
     * @param values by entry id, not rounded for display
     */
    List<StockOverviewRow> of(List<OverviewRow> rows, Map<Long, BigDecimal> values) {
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<Long, Product> products = repository.findProductsWithReferences(rows.stream()
                        .map(row -> row.product().product().id()).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(Product::getId, Function.identity()));
        List<KeyTag> tags = keys.findTags(products.values().stream().flatMap(product -> product.getKeyIds().stream())
                .collect(Collectors.toSet()));
        List<StockedEntryView> entries = entryViews.of(rows.stream().flatMap(row -> row.entries().stream()).toList(),
                values);
        List<StockAmounts.Item> items = rows.stream()
                .flatMap(row -> items(products.get(row.product().product().id()), row).stream()).toList();
        Read read = new Read(products, tags, entries.iterator(), amounts.describe(items).iterator());
        return rows.stream().map(row -> row(row, read)).toList();
    }

    /** The amounts of a row in the order {@link #row} takes them: all shown, by state, everything there is. */
    private static List<StockAmounts.Item> items(Product product, OverviewRow row) {
        List<StockAmounts.Item> items = new ArrayList<>();
        items.add(sum(product, row.entries()));
        byState(row.entries()).values().forEach(entries -> items.add(sum(product, entries)));
        items.add(sum(product, row.product().entries()));
        return items;
    }

    /** Packages of one barcode stay packages of that barcode when they are added up (FM-U-3). */
    private static StockAmounts.Item sum(Product product, List<AssessedEntry> entries) {
        Set<@Nullable Long> barcodes = entries.stream().map(entry -> entry.entry().productBarcodeId())
                .collect(Collectors.toSet());
        return new StockAmounts.Item(product, barcodes.size() == 1 ? barcodes.iterator().next() : null,
                entries.stream().map(entry -> entry.entry().amount()).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    private static Map<@Nullable Long, List<AssessedEntry>> byState(List<AssessedEntry> entries) {
        Map<@Nullable Long, List<AssessedEntry>> byState = new LinkedHashMap<>();
        entries.forEach(entry -> byState.computeIfAbsent(entry.entry().stateId(), _ -> new ArrayList<>())
                .add(entry));
        return byState;
    }

    private static StockOverviewRow row(OverviewRow row, Read read) {
        Product product = read.products().get(row.product().product().id());
        List<StockedEntryView> entries = row.entries().stream().map(_ -> read.entries().next()).toList();
        StockAmount amount = read.amounts().next();
        List<StockOverviewRow.StateAmount> byState = byState(row.entries()).keySet().stream()
                .map(stateId -> new StockOverviewRow.StateAmount(state(stateId, entries), read.amounts().next()))
                .sorted(BY_STATE).toList();
        StockAmount total = read.amounts().next();
        Set<Long> keyIds = product.getKeyIds();
        return new StockOverviewRow(RecordRef.of(product),
                product.getProductGroup() == null ? null : RecordRef.of(product.getProductGroup()),
                read.tags().stream().filter(tag -> keyIds.contains(tag.id())).toList(), product.isActive(),
                product.getBehaviour().stockTracked(), statuses(row), amount, byState, total,
                row.product().minimum(), row.dueDate(), row.chillFrom(), EntryPrice.shown(row.value()), entries);
    }

    private static @Nullable StateView state(@Nullable Long stateId, List<StockedEntryView> entries) {
        return entries.stream().map(entry -> entry.entry().state())
                .filter(state -> state != null && Objects.equals(state.id(), stateId)).findFirst().orElse(null);
    }

    private static Set<StockStatus> statuses(OverviewRow row) {
        Set<StockStatus> statuses = EnumSet.noneOf(StockStatus.class);
        statuses.addAll(row.product().statuses());
        row.entries().stream().map(AssessedEntry::statuses).flatMap(Collection::stream).forEach(statuses::add);
        return Collections.unmodifiableSet(statuses);
    }
}
