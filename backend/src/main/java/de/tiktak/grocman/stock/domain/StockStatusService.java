package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.LocationType;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import de.tiktak.grocman.stock.persistence.StockOverviewRepository;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The status of the stock today (FM-S-3, FM-CH-2, FM-S-6), for the API and for other modules: notifications, shopping
 * and meal plan ask here and never compare dates or amounts themselves.
 */
@Service
public class StockStatusService {

    /** By due date, those without one last; then by the name of the product. */
    private static final Pageable ALL_BY_DUE_DATE = Pageable.unpaged(Sort.by(OverviewRow.DUE_DATE,
            OverviewRow.PRODUCT));

    private final StatusCalendar calendar;
    private final StockAssessment assessment;
    private final StockValues stockValues;
    private final StockedEntryViews entryViews;
    private final StockOverviewRepository repository;

    StockStatusService(StatusCalendar calendar, StockAssessment assessment, StockValues stockValues,
            StockedEntryViews entryViews, StockOverviewRepository repository) {
        this.calendar = calendar;
        this.assessment = assessment;
        this.stockValues = stockValues;
        this.entryViews = entryViews;
        this.repository = repository;
    }

    /**
     * Every entry in stock with this status, by due date.
     *
     * @param status one of entries
     * @throws IllegalArgumentException for a status of products, see {@link #belowMinimum}
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<StockedEntryView> entriesWith(StockStatus status) {
        if (status.isOfProduct()) {
            throw new IllegalArgumentException("No entry has the status " + status);
        }
        return page(calendar.rules(), entry -> entry.statuses().contains(status), ALL_BY_DUE_DATE).getContent();
    }

    /**
     * The entries that have expired or are expiring.
     *
     * @param days counts in place of both lead times of the settings, also for the status of the entries;
     *     {@code null}: the settings
     */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page<StockedEntryView> expiring(@Nullable Integer days, Pageable pageable) {
        return page(days == null ? calendar.rules() : calendar.rules(days),
                entry -> entry.statuses().contains(StockStatus.EXPIRED)
                        || entry.statuses().contains(StockStatus.EXPIRING), pageable);
    }

    /** FM-S-6: everything in cooled locations; what is to be discarded is marked and never usable. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page<StockedEntryView> leftovers(Pageable pageable) {
        return page(calendar.rules(), entry -> entry.entry().locationType() == LocationType.COOLING, pageable);
    }

    /** All of them, by due date. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<StockedEntryView> leftovers() {
        return leftovers(ALL_BY_DUE_DATE).getContent();
    }

    /** The products below their minimum stock, with what is missing (FM-SH-8), by id. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public List<LowStock> belowMinimum() {
        Map<Long, MinimumStock> low = assessment.products(calendar.rules()).stream()
                .filter(product -> product.statuses().contains(StockStatus.BELOW_MIN))
                .collect(Collectors.toMap(product -> product.product().id(), AssessedProduct::minimum));
        return low.isEmpty() ? List.of() : repository.findProductsWithReferences(low.keySet()).stream()
                .sorted(Comparator.comparing(Product::getId))
                .map(product -> new LowStock(RecordRef.of(product), UnitSummary.of(product.getStockUnit()),
                        low.get(product.getId()))).toList();
    }

    /** W02.1: the same numbers as the counters of the overview without a filter. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public StockSummary summary() {
        Map<StockStatus, Long> counts = new StockSelection(assessment.products(calendar.rules()),
                StockOverviewFilter.ALL).counts();
        return new StockSummary(counts.get(StockStatus.EXPIRED), counts.get(StockStatus.EXPIRING),
                counts.get(StockStatus.TO_CHILL), counts.get(StockStatus.BELOW_MIN));
    }

    private Page<StockedEntryView> page(StatusRules rules, Predicate<AssessedEntry> wanted, Pageable pageable) {
        List<StockSelection.Part> parts = assessment.products(rules).stream()
                .flatMap(product -> product.entries().stream().filter(wanted)
                        .map(entry -> new StockSelection.Part(product, List.of(entry)))).toList();
        Map<Long, BigDecimal> values = stockValues.of(parts.stream().map(part -> part.entries().getFirst().entry())
                .toList()).byEntry();
        Page<OverviewRow> page = OverviewRow.page(parts.stream()
                .map(part -> OverviewRow.of(part, part.entries(), values)).toList(), pageable);
        return new PageImpl<>(entryViews.of(page.getContent().stream().map(row -> row.entries().getFirst()).toList(),
                values), pageable, page.getTotalElements());
    }
}
