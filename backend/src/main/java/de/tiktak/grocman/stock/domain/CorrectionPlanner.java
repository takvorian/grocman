package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.domain.ConversionContexts;
import de.tiktak.grocman.masterdata.domain.ConversionQuery;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.RecordReferences;
import de.tiktak.grocman.masterdata.domain.ReferencedUnits;
import de.tiktak.grocman.masterdata.domain.Resolution;
import de.tiktak.grocman.masterdata.domain.State;
import de.tiktak.grocman.masterdata.domain.Unit;
import de.tiktak.grocman.masterdata.domain.UnitConversionResolver;
import de.tiktak.grocman.masterdata.domain.UnitService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/**
 * Turns the lines of a correction into what is booked (FM-BK-16). An entry gets the amount and the dates that are
 * right; everything else about it is the matter of another booking type: a place is a transfer (FM-BK-11), a state a
 * state change (FM-BK-15), a wrong purchase is reversed and booked again (FM-BK-3). A found entry follows the rules of
 * a purchase, so {@link PurchasePlanner} plans it, freezer rules (FM-BK-12) included. The preview shows the same plan
 * and refuses the same, but what a form of found stock has not filled in yet. The number of queries does not depend on
 * the number of lines.
 */
@Component
class CorrectionPlanner {

    private static final String AMOUNT_FIELD = "amount";
    private static final String DUE_DATE_FIELD = "dueDate";

    private final PurchasePlanner purchases;
    private final RecordReferences references;
    private final UnitService units;
    private final UnitConversionResolver resolver;

    CorrectionPlanner(PurchasePlanner purchases, RecordReferences references, UnitService units,
            UnitConversionResolver resolver) {
        this.purchases = purchases;
        this.references = references;
        this.units = units;
        this.resolver = resolver;
    }

    /**
     * The records the lines name, by id; locked when the plan is booked.
     *
     * @param products those of the found entries
     */
    record Records(Map<Long, StockEntry> entries, Map<Long, Product> products) {
    }

    /** An entry line that can be worked on. */
    private record EntryLine(int index, CorrectionDraft.OfEntry line, StockEntry entry, @Nullable Unit unit) {

        String path() {
            return FieldPaths.line(index);
        }

        boolean isConvertible() {
            return line.amount() != null && unit != null;
        }

        /** Its unit has been named as a violation. */
        boolean lacksUnit() {
            return line.amount() != null && unit == null;
        }
    }

    /**
     * What is judged before everything else. A closed entry comes first: who names one has an old state before them
     * (FM-S-2).
     *
     * @throws BusinessRuleException 422 {@code STOCK_ENTRY_CLOSED} on each line whose entry is closed
     * @throws ValidationException 400 for {@link CorrectionDraft.Invalid} lines
     * @throws BusinessRuleException 422 {@code NAME_NOT_RESOLVED} for {@link CorrectionDraft.Unresolved} lines
     */
    void check(CorrectionDraft draft, Map<Long, StockEntry> entries) {
        List<EntryBookings.Named> named = new ArrayList<>();
        List<FieldViolation> violations = new ArrayList<>();
        for (int index = 0; index < draft.lines().size(); index++) {
            Long entryId = entryIdOf(draft.lines().get(index));
            if (entryId != null) {
                named.add(new EntryBookings.Named(FieldPaths.line(index), entryId));
            }
            if (draft.lines().get(index) instanceof CorrectionDraft.Invalid line) {
                violations.addAll(line.violations());
            }
        }
        EntryBookings.requireNoneUsedUp(named, entries);
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        for (CorrectionDraft.Line line : draft.lines()) {
            if (line instanceof CorrectionDraft.Unresolved unresolved) {
                throw unresolved.refusal();
            }
        }
    }

    static @Nullable Long entryIdOf(CorrectionDraft.Line line) {
        return switch (line) {
            case CorrectionDraft.OfEntry entry -> entry.stockEntryId();
            case CorrectionDraft.Invalid invalid -> invalid.stockEntryId();
            case CorrectionDraft.Found _, CorrectionDraft.Unresolved _ -> null;
        };
    }

    /**
     * One change per line, in the order of the lines, after {@link #check}.
     *
     * @param booking whether the plan is booked: then found stock needs amount, unit, location and the confirmation of
     *     FM-BK-12; everything else is refused in a preview as well
     * @param violations what the caller has found so far; all violations are reported together
     * @throws ValidationException 400 with every violated rule
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} naming the lines whose entry is not as the user has
     *     seen it
     */
    List<EntryChange> plan(CorrectionDraft draft, Records records, Instant occurredAt, boolean booking,
            List<FieldViolation> violations) {
        List<FieldViolation> stale = new ArrayList<>();
        List<EntryLine> lines = entryLines(draft, records.entries(), violations, stale);
        SortedMap<Integer, EntryChange> changes = new TreeMap<>(corrected(lines, violations));
        changes.putAll(found(draft, records.products(), occurredAt, booking, violations));
        if (!stale.isEmpty()) {
            throw ConflictException.onFields(ErrorCodes.CONCURRENT_MODIFICATION, stale);
        }
        return List.copyOf(changes.values());
    }

    private List<EntryLine> entryLines(CorrectionDraft draft, Map<Long, StockEntry> entries,
            List<FieldViolation> violations, List<FieldViolation> stale) {
        ReferencedUnits named = units.findReferenced(draft.lines().stream()
                .map(line -> line instanceof CorrectionDraft.OfEntry entry ? entry.unit() : null)
                .filter(Objects::nonNull).toList());
        List<EntryLine> lines = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        for (int index = 0; index < draft.lines().size(); index++) {
            if (draft.lines().get(index) instanceof CorrectionDraft.OfEntry line) {
                String path = FieldPaths.line(index);
                StockEntry entry = entries.get(line.stockEntryId());
                if (entry == null) {
                    violations.add(new FieldViolation(path + "stockEntryId", ErrorCodes.FIELD_UNKNOWN_ID));
                } else if (!seen.add(line.stockEntryId())) {
                    violations.add(new FieldViolation(path + "stockEntryId", ErrorCodes.FIELD_DUPLICATE));
                } else if (line.version() != entry.getVersion()) {
                    stale.add(new FieldViolation(path + "version", ErrorCodes.CONCURRENT_MODIFICATION));
                } else {
                    lines.add(new EntryLine(index, line, entry, line.unit() == null ? null
                            : EnteredUnits.find(named, path + "unit", line.unit(), entry.getProduct(), violations)));
                }
            }
        }
        return lines;
    }

    /** Also for a product that is inactive or no longer tracked: what is in stock can always be set right. */
    private Map<Integer, EntryChange> corrected(List<EntryLine> lines, List<FieldViolation> violations) {
        Iterator<Resolution> resolutions = converted(lines.stream().filter(EntryLine::isConvertible).toList());
        SortedMap<Integer, EntryChange> changes = new TreeMap<>();
        for (EntryLine next : lines) {
            CorrectionDraft.OfEntry line = next.line();
            EntryContent before = next.entry().getContent();
            BigDecimal amount = next.isConvertible() ? EnteredUnits.stockAmount(resolutions.next(), next.path(),
                    next.entry().getProduct(), violations) : next.lacksUnit() ? null : before.amount();
            if (line.dueDate() != null && next.entry().getProduct().getShelfLife().neverExpires()) {
                violations.add(new FieldViolation(next.path() + DUE_DATE_FIELD, ErrorCodes.FIELD_NEVER_EXPIRES)); // D35
            }
            if (amount == null) {
                continue; // the violation is named
            }
            LocalDate dueDate = corrected(line.dueDate(), line.clearDueDate(), before.dueDate());
            EntryContent after = withDates(before.withAmount(amount), dueDate, corrected(line.chillFrom(),
                    line.clearChillFrom(), ChillDates.following(next.entry().getProduct().getShelfLife(), before,
                            dueDate)));
            if (after.equals(before)) {
                violations.add(new FieldViolation(next.path() + firstGiven(line), ErrorCodes.FIELD_NOTHING_CHANGED));
            }
            changes.put(next.index(), new EntryChange.Change(next.entry(), after,
                    next.isConvertible() ? new EnteredAmount(line.amount(), next.unit()) : null));
        }
        return changes;
    }

    /** FM-U-5: with the package of the barcode the entry was bought with. */
    private Iterator<Resolution> converted(List<EntryLine> lines) {
        return lines.isEmpty() ? List.<Resolution>of().iterator()
                : resolver.tryResolveEach(lines.stream().map(next -> new ConversionQuery(next.line().amount(),
                        next.unit().getId(), next.entry().getProduct().getStockUnit().getId())).toList(),
                        lines.stream().map(next -> ConversionContexts.withBarcode(next.entry().getProduct(),
                                next.entry().getProductBarcodeId())).toList()).iterator();
    }

    private static @Nullable LocalDate corrected(@Nullable LocalDate given, boolean cleared,
            @Nullable LocalDate otherwise) {
        return given == null && !cleared ? otherwise : given;
    }

    private static EntryContent withDates(EntryContent content, @Nullable LocalDate dueDate,
            @Nullable LocalDate chillFrom) {
        return new EntryContent(content.amount(), content.state(), content.location(), dueDate, chillFrom,
                content.purchasedOn(), content.pricePerUnit(), content.opened(), content.openedOn(),
                content.frozenOn(), content.containerType(), content.tareWeight(), content.store(),
                content.productBarcodeId());
    }

    /** Where a form shows that the line changes nothing: at the field the user has filled in. */
    private static String firstGiven(CorrectionDraft.OfEntry line) {
        if (line.amount() != null) {
            return AMOUNT_FIELD;
        }
        if (line.dueDate() != null || line.clearDueDate()) {
            return DUE_DATE_FIELD;
        }
        return line.chillFrom() != null || line.clearChillFrom() ? "chillFrom" : "stockEntryId";
    }

    /** Throws when anything has been violated so far, in these lines or before. */
    private Map<Integer, EntryChange> found(CorrectionDraft draft, Map<Long, Product> products, Instant occurredAt,
            boolean booking, List<FieldViolation> violations) {
        List<Integer> indexes = new ArrayList<>();
        List<CorrectionDraft.Found> lines = new ArrayList<>();
        for (int index = 0; index < draft.lines().size(); index++) {
            if (draft.lines().get(index) instanceof CorrectionDraft.Found line) {
                indexes.add(index);
                lines.add(line);
            }
        }
        List<@Nullable State> states = states(lines, indexes, violations);
        PurchaseDraft entered = new PurchaseDraft(draft.head(),
                lines.stream().map(CorrectionDraft.Found::entry).toList(), draft.useDefaults());
        List<PlannedPurchaseLine> planned = purchases.plan(entered, position -> FieldPaths.line(indexes.get(position)),
                products, occurredAt, booking, violations);
        SortedMap<Integer, EntryChange> changes = new TreeMap<>();
        for (int position = 0; position < planned.size(); position++) {
            changes.put(indexes.get(position), planned.get(position).toChange(states.get(position)));
        }
        return changes;
    }

    private List<@Nullable State> states(List<CorrectionDraft.Found> lines, List<Integer> indexes,
            List<FieldViolation> violations) {
        references.preloadStates(lines.stream().map(CorrectionDraft.Found::stateId).filter(Objects::nonNull)
                .collect(Collectors.toSet()));
        List<@Nullable State> states = new ArrayList<>();
        for (int position = 0; position < lines.size(); position++) {
            states.add(references.state(FieldPaths.line(indexes.get(position)) + "stateId",
                    lines.get(position).stateId(), violations));
        }
        return states;
    }
}
