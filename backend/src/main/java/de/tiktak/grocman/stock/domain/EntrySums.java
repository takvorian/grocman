package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.text.UniqueNames;
import de.tiktak.grocman.masterdata.domain.Product;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;

/** How the entries of one product are added up, as a whole and by state: the same wherever a sum is shown. */
final class EntrySums {

    /** Fresh first, then by name (D11). */
    static final Comparator<StateAmount> BY_STATE = Comparator.comparing(StateAmount::state,
            Comparator.nullsFirst(Comparator.comparing((StateView state) -> UniqueNames.comparisonKey(state.name()))));

    private EntrySums() {
    }

    /** Packages of one barcode stay packages of that barcode when they are added up (FM-U-3). */
    static StockAmounts.Item of(Product product, Collection<AssessedEntry> entries) {
        Set<@Nullable Long> barcodes = entries.stream().map(entry -> entry.entry().productBarcodeId())
                .collect(Collectors.toSet());
        return new StockAmounts.Item(product, barcodes.size() == 1 ? barcodes.iterator().next() : null,
                entries.stream().map(entry -> entry.entry().amount()).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    /** By the id of the state, {@code null}: fresh. */
    static Map<@Nullable Long, List<AssessedEntry>> byState(Collection<AssessedEntry> entries) {
        Map<@Nullable Long, List<AssessedEntry>> byState = new LinkedHashMap<>();
        entries.forEach(entry -> byState.computeIfAbsent(entry.entry().stateId(), _ -> new ArrayList<>())
                .add(entry));
        return byState;
    }
}
