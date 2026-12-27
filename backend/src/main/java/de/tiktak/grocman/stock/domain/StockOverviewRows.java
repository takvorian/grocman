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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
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

    /** What the rows show, read for all of them together; an amount is found by what was asked for. */
    private record Read(Map<Long, Product> products, List<KeyTag> tags, Map<Long, StockedEntryView> entries,
            Map<StockAmounts.Item, StockAmount> amounts) {

        private Product product(OverviewRow row) {
            return products.get(row.product().product().id());
        }

        private StockAmount sum(OverviewRow row, List<AssessedEntry> entries) {
            return amounts.get(item(product(row), entries));
        }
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
        Map<Long, StockedEntryView> entries = entryViews.of(rows.stream().flatMap(row -> row.entries().stream())
                        .toList(), values).stream()
                .collect(Collectors.toMap(view -> view.entry().id(), Function.identity()));
        Read read = new Read(products, tags, entries, amounts(rows, products));
        return rows.stream().map(row -> row(row, read)).toList();
    }

    /** The amounts of all rows: of the entries shown, by state, and of everything there is of the product. */
    private Map<StockAmounts.Item, StockAmount> amounts(List<OverviewRow> rows, Map<Long, Product> products) {
        List<StockAmounts.Item> items = rows.stream().flatMap(row -> Stream.concat(
                        Stream.of(row.entries(), row.product().entries()), byState(row.entries()).values().stream())
                .map(entries -> item(products.get(row.product().product().id()), entries))).distinct().toList();
        List<StockAmount> described = amounts.describe(items);
        return IntStream.range(0, items.size()).boxed().collect(Collectors.toMap(items::get, described::get));
    }

    /** Packages of one barcode stay packages of that barcode when they are added up (FM-U-3). */
    private static StockAmounts.Item item(Product product, List<AssessedEntry> entries) {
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
        Product product = read.product(row);
        List<StockedEntryView> entries = row.entries().stream().map(entry -> read.entries().get(entry.entry().id()))
                .toList();
        List<StockOverviewRow.StateAmount> byState = byState(row.entries()).entrySet().stream()
                .map(state -> new StockOverviewRow.StateAmount(state(state.getKey(), entries),
                        read.sum(row, state.getValue()))).sorted(BY_STATE).toList();
        Set<Long> keyIds = product.getKeyIds();
        return new StockOverviewRow(RecordRef.of(product), product.getKind(),
                product.getProductGroup() == null ? null : RecordRef.of(product.getProductGroup()),
                read.tags().stream().filter(tag -> keyIds.contains(tag.id())).toList(), product.isActive(),
                product.getBehaviour().stockTracked(), statuses(row), read.sum(row, row.entries()), byState,
                read.sum(row, row.product().entries()), row.product().minimum(), row.dueDate(), row.chillFrom(),
                EntryPrice.shown(row.value()), entries);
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
