package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.masterdata.domain.StateAction;
import de.tiktak.grocman.masterdata.domain.StateActionLookup;
import de.tiktak.grocman.stock.persistence.StockEntryRepository;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/** Reads the entries of a page in full, all of them together. */
@Component
class StockedEntryViews {

    private final StockEntryRepository entries;
    private final StockViews views;
    private final StateActionLookup stateActions;

    StockedEntryViews(StockEntryRepository entries, StockViews views, StateActionLookup stateActions) {
        this.entries = entries;
        this.views = views;
        this.stateActions = stateActions;
    }

    /** The entries with these ids, closed ones too, in no particular order. */
    List<StockEntryView> of(Collection<Long> ids) {
        return ids.isEmpty() ? List.of() : views.entries(entries.findWithReferencesByIdIn(ids));
    }

    /**
     * One view per entry, in their order.
     *
     * @param values by entry id, not rounded for display
     */
    List<StockedEntryView> of(List<AssessedEntry> assessed, Map<Long, BigDecimal> values) {
        if (assessed.isEmpty()) {
            return List.of();
        }
        Map<Long, StockEntryView> read = views.entries(entries.findWithReferencesByIdIn(
                assessed.stream().map(entry -> entry.entry().id()).toList())).stream()
                .collect(Collectors.toMap(StockEntryView::id, Function.identity()));
        Map<Long, List<StateAction>> actions = stateActions.find(assessed.stream()
                .map(entry -> entry.product().id()).collect(Collectors.toSet())).stream()
                .collect(Collectors.groupingBy(StateAction::productId));
        return assessed.stream().map(entry -> {
            OpenEntry open = entry.entry();
            return new StockedEntryView(read.get(open.id()), entry.product().kind(),
                    entry.product().dueType(), open.locationType(),
                    entry.statuses(), entry.discard(), EntryPrice.shown(values.get(open.id())),
                    actions.getOrDefault(open.productId(), List.of()).stream()
                            .filter(action -> Objects.equals(action.fromStateId(), open.stateId())).toList());
        }).toList();
    }
}
