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

    private final StatusCalendar calendar;
    private final StockAssessment assessment;
    private final StockOverviewRepository repository;
    private final RecordReferences references;
    private final StockAmounts amounts;

    ProductStockService(StatusCalendar calendar, StockAssessment assessment, StockOverviewRepository repository,
            RecordReferences references, StockAmounts amounts) {
        this.calendar = calendar;
        this.assessment = assessment;
        this.repository = repository;
        this.references = references;
        this.amounts = amounts;
    }

    /** Empty when there is no such product; a product without stock has the amount 0. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Optional<ProductStock> find(long productId) {
        return assessment.products(calendar.rules()).stream().filter(found -> found.product().id() == productId)
                .findFirst().map(this::describe);
    }

    private ProductStock describe(AssessedProduct found) {
        Product product = repository.findProductsWithReferences(Set.of(found.product().id())).getFirst();
        Map<@Nullable Long, List<AssessedEntry>> byState = EntrySums.byState(found.entries());
        Map<Long, State> states = references.findStates(byState.keySet().stream().filter(Objects::nonNull)
                .collect(Collectors.toSet()));
        List<Collection<AssessedEntry>> sums = new ArrayList<>(List.of(found.entries()));
        sums.addAll(byState.values());
        List<StockAmount> described = amounts.describe(sums.stream().map(entries -> EntrySums.of(product, entries))
                .toList());
        List<StateAmount> inStates = new ArrayList<>();
        for (Long stateId : byState.keySet()) {
            inStates.add(new StateAmount(stateId == null ? null : StateView.of(states.get(stateId)),
                    described.get(inStates.size() + 1)));
        }
        return new ProductStock(described.getFirst(), inStates.stream().sorted(EntrySums.BY_STATE).toList());
    }
}
