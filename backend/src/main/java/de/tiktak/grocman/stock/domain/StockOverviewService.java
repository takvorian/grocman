package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.ProductLookup;
import de.tiktak.grocman.stock.persistence.StockOverviewRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The stock overview (FM-S-5, W03). All its reads see the same state of the database, so that rows, sums and counters
 * fit together.
 */
@Service
public class StockOverviewService {

    private final StatusCalendar calendar;
    private final StockAssessment assessment;
    private final StockOverviewRepository repository;
    private final ProductLookup lookup;
    private final StockValues stockValues;
    private final StockOverviewRows overviewRows;

    StockOverviewService(StatusCalendar calendar, StockAssessment assessment, StockOverviewRepository repository,
            ProductLookup lookup, StockValues stockValues, StockOverviewRows overviewRows) {
        this.calendar = calendar;
        this.assessment = assessment;
        this.repository = repository;
        this.lookup = lookup;
        this.stockValues = stockValues;
        this.overviewRows = overviewRows;
    }

    /** @param grouped {@code true}: one row per product, {@code false}: one per entry, or per product without any */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public StockOverview overview(StockOverviewFilter filter, boolean grouped, Pageable pageable) {
        Predicate<StockedProduct> wanted = productFilter(filter);
        StockSelection selection = new StockSelection(assessment.products(calendar.rules()).stream()
                .filter(product -> wanted.test(product.product())).toList(), filter);
        List<StockSelection.Part> parts = selection.parts();
        List<OpenEntry> entries = parts.stream().flatMap(part -> part.entries().stream()).map(AssessedEntry::entry)
                .toList();
        StockValues.Values worth = stockValues.of(entries);
        Map<Long, BigDecimal> values = worth.byEntry();
        Page<OverviewRow> page = OverviewRow.page(parts.stream()
                .flatMap(part -> grouped ? Stream.of(OverviewRow.of(part, part.entries(), values))
                        : single(part, values)).toList(), pageable);
        return new StockOverview(new PageImpl<>(overviewRows.of(page.getContent(), values), pageable,
                page.getTotalElements()), parts.size(), entries.size(), worth.total(), worth.atLastPrice(),
                worth.withoutPrice(), selection.counts());
    }

    private static Stream<OverviewRow> single(StockSelection.Part part, Map<Long, BigDecimal> values) {
        return part.entries().isEmpty() ? Stream.of(OverviewRow.of(part, List.of(), values))
                : part.entries().stream().map(entry -> OverviewRow.of(part, List.of(entry), values));
    }

    private Predicate<StockedProduct> productFilter(StockOverviewFilter filter) {
        Predicate<StockedProduct> wanted = filter::matchesGroup;
        if (filter.text() != null && !filter.text().isBlank()) {
            Set<Long> found = lookup.findIds(filter.text());
            wanted = wanted.and(product -> found.contains(product.id()));
        }
        if (!filter.keyIds().isEmpty()) {
            Set<Long> tagged = repository.findProductIdsByTags(filter.keyIds());
            wanted = wanted.and(product -> tagged.contains(product.id()));
        }
        return wanted;
    }
}
