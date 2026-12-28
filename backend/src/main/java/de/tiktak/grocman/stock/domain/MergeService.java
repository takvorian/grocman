package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.domain.Location;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Merges (FM-BK-14, FM-CT-3): several entries of one product in one state are poured together. One of them takes up the
 * others, which are used up; what comes out is decided by {@link EntryMerge}.
 */
@Service
public class MergeService {

    private static final String TARGET_FIELD = "targetEntryId";
    private static final String ENTRIES_FIELD = "entries";
    private static final String DUE_DATE_FIELD = "dueDate";

    private final EntryBookings bookings;
    private final PartLocations locations;
    private final StockAmounts amounts;

    MergeService(EntryBookings bookings, PartLocations locations, StockAmounts amounts) {
        this.bookings = bookings;
        this.locations = locations;
        this.amounts = amounts;
    }

    /** What is booked. */
    private record Plan(EntryMerge merge, EntryContent result) {

        List<EntryChange> toChanges() {
            return merge.toChanges(result);
        }
    }

    /** An entry together with where the request names it. */
    private record Named(String path, long version, StockEntry entry) {

        EntryContent content() {
            return entry.getContent();
        }
    }

    /**
     * Books a merge. The refusals come in the order in which they matter to the user: an entry that is used up or has
     * changed is shown to them as it was, so nothing else is checked; entries that do not belong together have no
     * result to check.
     *
     * @throws BusinessRuleException 422 {@code STOCK_ENTRY_CLOSED}; {@code MERGE_NOT_POSSIBLE} when the entries differ
     *     in product or state
     * @throws ConflictException 409 {@code CONCURRENT_MODIFICATION} naming the entries that have changed
     * @throws ValidationException 400 with every other rule violated
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BookingView book(MergeDraft draft) {
        return bookings.book(command(draft), planner(draft), Plan::toChanges);
    }

    /** What {@link #book} would book now, without booking. */
    @Transactional(readOnly = true)
    public MergePreview preview(MergeDraft draft) {
        EntryBookings.Previewed<Plan> previewed = bookings.previewed(command(draft), planner(draft));
        PreviewHead head = previewed.head();
        EntryMerge merge = previewed.plan().merge();
        return new MergePreview(head.occurredAt(), head.key(), head.keyRequired(),
                RecordRef.of(merge.target().getProduct()), StateView.of(merge.target().getContent().state()),
                merge.target().getId(), merge.dueDate(MergeDueDateRule.EARLIEST),
                merge.dueDate(MergeDueDateRule.LATEST), shown(previewed.plan()));
    }

    private static EntryBookings.Command command(MergeDraft draft) {
        List<EntryBookings.Named> named = new ArrayList<>();
        for (MergeDraft.Entry entry : draft.entries()) {
            named.add(new EntryBookings.Named(path(named.size()), entry.stockEntryId()));
        }
        return new EntryBookings.Command(BookingType.MERGE, draft.head(), draft.useDefaults(), named);
    }

    private static String path(int index) {
        return FieldPaths.element(ENTRIES_FIELD, index);
    }

    // --- deciding -----------------------------------------------------------------------------------------------

    private EntryBookings.Planner<Plan> planner(MergeDraft draft) {
        return (found, rules, violations) -> plan(draft, found, rules, violations);
    }

    private Plan plan(MergeDraft draft, Map<Long, StockEntry> found, PartChange.Rules rules,
            List<FieldViolation> violations) {
        List<Named> named = named(draft.entries(), found);
        requireUnchanged(named);
        List<StockEntry> entries = named.stream().map(Named::entry).distinct().toList();
        if (entries.isEmpty()) {
            throw new ValidationException(violations);
        }
        StockEntry target = target(draft, entries, violations);
        requireAlike(target, named);
        Location location = draft.locationId() == null ? null
                : locations.find("locationId", draft.locationId(), target, violations);
        EntryMerge merge = new EntryMerge(target, entries,
                location == null ? target.getContent().location() : location, rules);
        LocalDate dueDate = dueDate(draft, merge, violations);
        check(draft, merge, rules, violations);
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        return new Plan(merge, merge.result(dueDate));
    }

    private static List<Named> named(List<MergeDraft.Entry> entries, Map<Long, StockEntry> found) {
        List<Named> named = new ArrayList<>();
        for (int index = 0; index < entries.size(); index++) {
            MergeDraft.Entry entry = entries.get(index);
            if (found.containsKey(entry.stockEntryId())) {
                named.add(new Named(path(index), entry.version(), found.get(entry.stockEntryId())));
            }
        }
        return named;
    }

    /** What the user decided on: the amounts, dates and containers of all entries. */
    private static void requireUnchanged(List<Named> named) {
        List<FieldViolation> stale = named.stream().filter(next -> next.version() != next.entry().getVersion())
                .map(next -> new FieldViolation(next.path() + "version", ErrorCodes.CONCURRENT_MODIFICATION)).toList();
        if (!stale.isEmpty()) {
            throw ConflictException.onFields(ErrorCodes.CONCURRENT_MODIFICATION, stale);
        }
    }

    /** The one asked for, else the largest, of equal ones the oldest. */
    private static StockEntry target(MergeDraft draft, List<StockEntry> entries, List<FieldViolation> violations) {
        Long asked = draft.targetEntryId();
        if (asked != null && draft.entries().stream().noneMatch(entry -> entry.stockEntryId() == asked)) {
            violations.add(new FieldViolation(TARGET_FIELD, ErrorCodes.FIELD_MERGE_TARGET_UNKNOWN));
        }
        return entries.stream().filter(entry -> entry.getId().equals(asked)).findFirst()
                .orElseGet(() -> entries.stream().min(Comparator
                        .comparing((StockEntry entry) -> entry.getContent().amount()).reversed()
                        .thenComparing(StockEntry::getId)).orElseThrow());
    }

    /** FM-BK-14: the same product and the same state, which may be none. */
    private static void requireAlike(StockEntry target, List<Named> named) {
        List<FieldViolation> different = new ArrayList<>();
        for (Named next : named) {
            if (!next.entry().getProduct().equals(target.getProduct())) {
                different.add(new FieldViolation(next.path() + EntryBookings.ENTRY_FIELD,
                        ErrorCodes.FIELD_MERGE_PRODUCT_DIFFERS, target.getProduct().getName()));
            } else if (!Objects.equals(next.content().state(), target.getContent().state())) {
                different.add(new FieldViolation(next.path() + EntryBookings.ENTRY_FIELD,
                        ErrorCodes.FIELD_MERGE_STATE_DIFFERS));
            }
        }
        if (!different.isEmpty()) {
            throw BusinessRuleException.onFields(ErrorCodes.MERGE_NOT_POSSIBLE, different);
        }
    }

    private static @Nullable LocalDate dueDate(MergeDraft draft, EntryMerge merge, List<FieldViolation> violations) {
        LocalDate own = draft.dueDate();
        if (own == null) {
            return merge.dueDate(draft.dueDateRule() == null ? MergeDueDateRule.EARLIEST : draft.dueDateRule());
        }
        if (draft.dueDateRule() != null) { // two answers to one question
            violations.add(new FieldViolation(DUE_DATE_FIELD, ErrorCodes.FIELD_INVALID));
        } else if (merge.target().getProduct().getShelfLife().neverExpires()
                && !merge.presentDueDates().contains(own)) {
            violations.add(new FieldViolation(DUE_DATE_FIELD, ErrorCodes.FIELD_NEVER_EXPIRES)); // D35
        }
        return own;
    }

    private static void check(MergeDraft draft, EntryMerge merge, PartChange.Rules rules,
            List<FieldViolation> violations) {
        if (!merge.isStorable()) {
            violations.add(new FieldViolation(ENTRIES_FIELD, ErrorCodes.FIELD_RESULT_AMOUNT_OUT_OF_RANGE));
        }
        if (merge.has(FreezerPassage.FREEZING)) {
            PartChange.requireConfirmation(merge.target().getProduct(), FreezerPassage.FREEZING, "",
                    rules.booking() && !draft.freezingConfirmed(), violations);
        }
    }

    // --- preview ------------------------------------------------------------------------------------------------

    private MergePreview.Result shown(Plan plan) {
        EntryMerge merge = plan.merge();
        EntryContent result = plan.result();
        Product product = merge.target().getProduct();
        StockAmount amount = amounts.describe(List.of(new StockAmounts.Item(product, result.productBarcodeId(),
                result.amount()))).getFirst();
        boolean freezing = merge.has(FreezerPassage.FREEZING);
        return new MergePreview.Result(amount, RecordRef.of(result.location()), result.dueDate(), result.chillFrom(),
                result.purchasedOn(), EntryPrice.shown(result.pricePerUnit()),
                EntryPrice.value(result.pricePerUnit(), result.amount()), merge.isPriceMissing(),
                StockViews.store(result.store()), result.productBarcodeId(), result.opened(), result.openedOn(),
                result.frozenOn(), StockViews.containerType(result.containerType()), result.tareWeight(),
                merge.target().getNote(), freezing, merge.has(FreezerPassage.THAWING),
                freezing && FreezerPassage.FREEZING.isUnsuitableFor(product));
    }
}
