package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.RecordReferences;
import de.tiktak.grocman.masterdata.domain.State;
import de.tiktak.grocman.stock.persistence.StockOverviewRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What there is of one product (W04.2, FM-QR-2), from the same source and added up like its row of the overview. The
 * number of statements does not depend on what there is.
 */
@Service
public class ProductStockService {

    /** The sums before those by state: everything and what is opened. */
    private static final int TOTAL_SUMS = 2;

    private final StatusCalendar calendar;
    private final StockAssessment assessment;
    private final StockOverviewRepository repository;
    private final RecordReferences references;
    private final StockAmounts amounts;
    private final StockValues values;

    ProductStockService(StatusCalendar calendar, StockAssessment assessment, StockOverviewRepository repository,
            RecordReferences references, StockAmounts amounts, StockValues values) {
        this.calendar = calendar;
        this.assessment = assessment;
        this.repository = repository;
        this.references = references;
        this.amounts = amounts;
        this.values = values;
    }

    /** Empty when there is no such product; a product without stock has the amount 0. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Optional<ProductStock> find(long productId) {
        return assessed(productId).map(found -> describe(found).stock());
    }

    /** Likewise with the number of entries, what is opened and what it is worth (W04.1, W04.2). */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Optional<ProductStockDetails> findDetails(long productId) {
        return assessed(productId).map(this::details);
    }

    private ProductStockDetails details(AssessedProduct found) {
        Described described = describe(found);
        StockValues.Values worth = values.of(found.entries().stream().map(AssessedEntry::entry).toList());
        int entries = found.entries().size();
        return new ProductStockDetails(described.stock(), entries, described.opened(),
                entries > 0 && worth.withoutPrice() == entries ? null : worth.total(), worth.atLastPrice(),
                worth.withoutPrice());
    }

    private Optional<AssessedProduct> assessed(long productId) {
        return assessment.products(calendar.rules()).stream().filter(found -> found.product().id() == productId)
                .findFirst();
    }

    /** @param opened the part of the stock that is opened */
    private record Described(ProductStock stock, StockAmount opened) {
    }

    /** The conversions are read once for all sums. */
    private Described describe(AssessedProduct found) {
        Product product = repository.findProductsWithReferences(Set.of(found.product().id())).getFirst();
        Map<@Nullable Long, List<AssessedEntry>> byState = EntrySums.byState(found.entries());
        Map<Long, State> states = references.findStates(byState.keySet().stream().filter(Objects::nonNull)
                .collect(Collectors.toSet()));
        List<Collection<AssessedEntry>> sums = new ArrayList<>(List.of(found.entries(),
                found.entries().stream().filter(entry -> entry.entry().opened()).toList()));
        sums.addAll(byState.values());
        List<StockAmount> described = amounts.describe(sums.stream().map(entries -> EntrySums.of(product, entries))
                .toList());
        List<StateAmount> inStates = new ArrayList<>();
        for (Long stateId : byState.keySet()) {
            inStates.add(new StateAmount(stateId == null ? null : StateView.of(states.get(stateId)),
                    described.get(inStates.size() + TOTAL_SUMS)));
        }
        return new Described(new ProductStock(described.getFirst(),
                inStates.stream().sorted(EntrySums.BY_STATE).toList()), described.get(1));
    }
}
