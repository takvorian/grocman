package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.domain.Location;
import de.tiktak.grocman.masterdata.domain.ProductTransition;
import de.tiktak.grocman.masterdata.domain.ProductTransitionService;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.masterdata.domain.RecordReferences;
import de.tiktak.grocman.masterdata.domain.ReferencedUnits;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * State changes (FM-BK-15, FM-ST-2 to FM-ST-4): an action turns an entry or a part of it into another state. Only the
 * transitions of the product from the present state of the entry are possible (FM-ST-3). What {@link StateChange}
 * proposes can be changed by the request, the amount that comes out included; its value stays that of what went in.
 */
@Service
public class StateChangeService {

    private static final String ACTION_FIELD = "actionId";
    private static final String RESULT_FIELD = "resultAmount";

    private final EntryBookings bookings;
    private final EntryAmounts amounts;
    private final RequestedAmounts requested;
    private final StockAmounts shown;
    private final PartLocations locations;
    private final RecordReferences references;
    private final ProductTransitionService transitions;

    StateChangeService(EntryBookings bookings, EntryAmounts amounts, RequestedAmounts requested, StockAmounts shown,
            PartLocations locations, RecordReferences references, ProductTransitionService transitions) {
        this.bookings = bookings;
        this.amounts = amounts;
        this.requested = requested;
        this.shown = shown;
        this.locations = locations;
        this.references = references;
        this.transitions = transitions;
    }

    /** What the result of a line was entered as, and how much that is in the stock unit. */
    private record GivenResult(@Nullable EnteredAmount entered, @Nullable BigDecimal stockAmount) {

        /** The yield factor decides. */
        static final GivenResult NONE = new GivenResult(null, null);
    }

    /** A line of a known entry with its transition. */
    private record Worked(StateChangeDraft.Line line, StateChange change, EntryContent content, GivenResult given) {

        StateChangeDraft.@Nullable Result result() {
            return line.result();
        }

        EntryAmounts.Asked asked() {
            return new EntryAmounts.Asked(change.path(), change.entry(), line.amount(), line.unit());
        }

        Worked withGiven(GivenResult result) {
            return new Worked(line, change, content, result);
        }

        /** @return {@code null} after adding what is wrong with the amount that comes out */
        @Nullable Plan plan(EntryAmounts.Taken taken, List<FieldViolation> violations) {
            BigDecimal result = given.stockAmount() == null ? change.yieldOf(taken.stockAmount()) : given.stockAmount();
            BigDecimal price = result.signum() == 0 ? null
                    : EntryPrice.ofResult(content.pricePerUnit(), taken.stockAmount(), result);
            String refusal = refusal(result, price);
            if (refusal != null) {
                violations.add(new FieldViolation(change.path() + RESULT_FIELD, refusal));
                return null;
            }
            return new Plan(change.transition(), EntryDivision.of(change.entry(), new EntryDivision.Part(
                    taken.stockAmount(), taken.entered(), content.withAmount(result).withPricePerUnit(price))),
                    given.entered());
        }

        private static @Nullable String refusal(BigDecimal result, @Nullable BigDecimal price) {
            if (result.signum() == 0 || !EntryContent.isStorable(result)) {
                return ErrorCodes.FIELD_RESULT_AMOUNT_OUT_OF_RANGE;
            }
            return EntryPrice.isStorable(price) ? null : ErrorCodes.FIELD_PRICE_OUT_OF_RANGE;
        }
    }

    /** @param entered the result as the user gave it; {@code null}: by the yield factor */
    private record Plan(ProductTransition transition, EntryDivision division, @Nullable EnteredAmount entered) {

        private EntryDivision.Part part() {
            return division.parts().getFirst();
        }

        /** Unlike a part that only moves, what goes in and what comes out are two amounts, each in its own row. */
        List<EntryChange> toChanges() {
            List<EntryChange> changes = division.toChanges();
            return division.isWhole() ? changes : List.of(
                    new EntryChange.Change(division.entry(), ((EntryChange.Change) changes.getFirst()).after(),
                            part().entered()),
                    new EntryChange.Create(((EntryChange.Create) changes.getLast()).entry(),
                            division.entry().getContent(), entered));
        }

        StockAmounts.Item taken() {
            return new StockAmounts.Item(division.entry().getProduct(), division.entry().getProductBarcodeId(),
                    part().taken());
        }
    }

    /**
     * Books state changes, all lines or none.
     *
     * @throws BusinessRuleException 422 {@code STOCK_ENTRY_CLOSED}; {@code STATE_CHANGE_NOT_POSSIBLE} on each action
     *     that does not exist for the product in the state of the entry; {@code STOCK_AMOUNT_EXCEEDED}
     * @throws ValidationException 400 with every violated rule
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION}, also when an entry
     *     is not as the user has seen it
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BookingView book(StateChangeDraft draft) {
        return bookings.book(command(draft), planner(draft),
                plans -> plans.stream().flatMap(plan -> plan.toChanges().stream()).toList());
    }

    /** What {@link #book} would book now, without booking. */
    @Transactional(readOnly = true)
    public StateChangePreview preview(StateChangeDraft draft) {
        EntryBookings.Previewed<List<Plan>> previewed = bookings.previewed(command(draft), planner(draft));
        PreviewHead head = previewed.head();
        return new StateChangePreview(head.occurredAt(), head.key(), head.keyRequired(), lines(previewed.plan()));
    }

    private static EntryBookings.Command command(StateChangeDraft draft) {
        List<EntryBookings.Named> named = new ArrayList<>();
        for (StateChangeDraft.Line line : draft.lines()) {
            named.add(new EntryBookings.Named(FieldPaths.line(named.size()), line.stockEntryId(),
                    line.version()));
        }
        return new EntryBookings.Command(BookingType.STATE_CHANGE, draft.head(), draft.useDefaults(), named);
    }

    // --- deciding -----------------------------------------------------------------------------------------------

    private EntryBookings.Planner<List<Plan>> planner(StateChangeDraft draft) {
        return (found, rules, violations) -> plan(draft.lines(), found, rules, violations);
    }

    private List<Plan> plan(List<StateChangeDraft.Line> lines, Map<Long, StockEntry> found, PartChange.Rules rules,
            List<FieldViolation> violations) {
        Map<Integer, ProductTransition> possible = possible(lines, found);
        references.preload(List.of(), new RecordReferences.Ids(lines.stream().map(StateChangeDraft.Line::locationId)
                .filter(Objects::nonNull).collect(Collectors.toSet()), Set.of(), Set.of(), Set.of()));
        List<Worked> worked = withResults(possible.entrySet().stream().map(next -> worked(
                FieldPaths.line(next.getKey()), lines.get(next.getKey()), found, next.getValue(), rules, violations))
                .toList(), violations);
        Iterator<EntryAmounts.Taken> taken = amounts.take(worked.stream().map(Worked::asked).toList(), violations)
                .iterator();
        List<Plan> plans = worked.stream().map(line -> line.plan(taken.next(), violations)).filter(Objects::nonNull)
                .toList();
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        return plans;
    }

    private Worked worked(String path, StateChangeDraft.Line line, Map<Long, StockEntry> found,
            ProductTransition transition, PartChange.Rules rules, List<FieldViolation> violations) {
        StockEntry entry = found.get(line.stockEntryId());
        requireActive(path, transition, violations);
        line.dates().checkKeepingDueDate(path, violations);
        StateChange change = new StateChange(path, entry, transition,
                location(path, line, entry, transition, rules, violations), line.dates(), line.freezingConfirmed());
        return new Worked(line, change, change.applied(rules, violations), GivenResult.NONE);
    }

    /** FM-ST-3: per line of a known entry its transition, in the order of the lines. */
    private Map<Integer, ProductTransition> possible(List<StateChangeDraft.Line> lines, Map<Long, StockEntry> found) {
        List<ProductTransition> known = transitions.findForActions(
                found.values().stream().map(entry -> entry.getProduct().getId()).collect(Collectors.toSet()),
                lines.stream().map(StateChangeDraft.Line::actionId).collect(Collectors.toSet()));
        Map<Integer, ProductTransition> possible = new TreeMap<>();
        List<FieldViolation> impossible = new ArrayList<>();
        for (int index = 0; index < lines.size(); index++) {
            StateChangeDraft.Line line = lines.get(index);
            StockEntry entry = found.get(line.stockEntryId());
            if (entry != null) {
                ProductTransition transition = known.stream().filter(next -> isFor(next, line, entry)).findFirst()
                        .orElse(null);
                if (transition == null) {
                    impossible.add(new FieldViolation(FieldPaths.line(index) + ACTION_FIELD,
                            ErrorCodes.STATE_CHANGE_NOT_POSSIBLE, entry.getProduct().getName()));
                } else {
                    possible.put(index, transition);
                }
            }
        }
        if (!impossible.isEmpty()) {
            throw BusinessRuleException.onFields(ErrorCodes.STATE_CHANGE_NOT_POSSIBLE, impossible);
        }
        return possible;
    }

    private static boolean isFor(ProductTransition transition, StateChangeDraft.Line line, StockEntry entry) {
        return transition.getAction().getId() == line.actionId()
                && transition.getProduct().equals(entry.getProduct())
                && Objects.equals(transition.getFromState(), entry.getContent().state());
    }

    /** An action or a state that is no longer used gets no new stock. */
    private static void requireActive(String path, ProductTransition transition, List<FieldViolation> violations) {
        if (!transition.getAction().isActive()) {
            violations.add(new FieldViolation(path + ACTION_FIELD, ErrorCodes.FIELD_REFERENCE_INACTIVE));
        } else if (!transition.getToState().isActive()) {
            violations.add(new FieldViolation(path + ACTION_FIELD, ErrorCodes.FIELD_TARGET_STATE_INACTIVE));
        }
    }

    /** A target location that is no longer active is not proposed. */
    private @Nullable Location location(String path, StateChangeDraft.Line line, StockEntry entry,
            ProductTransition transition, PartChange.Rules rules, List<FieldViolation> violations) {
        if (line.locationId() != null) {
            return locations.find(path + "locationId", line.locationId(), entry, violations);
        }
        Location proposed = transition.getTargetLocation();
        return rules.useDefaults() && proposed != null && proposed.isActive() ? proposed : null;
    }

    // --- amount and value ---------------------------------------------------------------------------------------

    /** The lines with the results that are given, all converted together. */
    private List<Worked> withResults(List<Worked> lines, List<FieldViolation> violations) {
        ReferencedUnits units = requested.findUnits(lines.stream().map(Worked::result)
                .map(result -> result == null ? null : result.unit()));
        List<PlannedWithdrawal.Asked> given = lines.stream().filter(line -> line.result() != null)
                .map(line -> RequestedAmounts.ofEntry(line.change().path() + RESULT_FIELD + ".", line.change().entry(),
                        line.result().amount(), line.result().unit(), units, violations)).toList();
        Iterator<PlannedWithdrawal.Asked> entered = given.iterator();
        Iterator<@Nullable BigDecimal> converted = requested.inStockUnits(given, violations).iterator();
        return lines.stream().map(line -> line.result() == null ? line : line.withGiven(new GivenResult(
                new EnteredAmount(line.result().amount(), entered.next().unit()), converted.next()))).toList();
    }

    // --- preview ------------------------------------------------------------------------------------------------

    private List<StateChangePreview.Line> lines(List<Plan> plans) {
        Iterator<StockAmount> taken = shown.describe(plans.stream().map(Plan::taken).toList()).iterator();
        Iterator<DivisionPreview.Line> divided = bookings.lines(plans.stream().map(Plan::division).toList())
                .iterator();
        return plans.stream().map(plan -> line(plan, divided.next(), taken.next())).toList();
    }

    private static StateChangePreview.Line line(Plan plan, DivisionPreview.Line divided, StockAmount taken) {
        ProductTransition transition = plan.transition();
        return new StateChangePreview.Line(divided.stockEntryId(), divided.product(),
                RecordRef.of(transition.getAction()), transition.getYieldFactor(), transition.getDueMode(),
                transition.getDueDays(), divided.state(), StateView.of(transition.getToState()), taken,
                plan.division().entry().getContent().pricePerUnit() == null, divided.parts().getFirst(),
                divided.rest());
    }
}
