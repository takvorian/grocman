package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.BookingTypeService;
import de.tiktak.grocman.key.domain.KeyTag;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.RecordReferences;
import de.tiktak.grocman.stock.persistence.StockEntryRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Withdrawals: consumption (FM-BK-8) and spoilage (FM-BK-9). Both do the same to the stock and differ in their type,
 * hence in their key, and in what a request may name. The value withdrawn is not stored apart: the row has the
 * price of its entry and the amount (D50).
 *
 * <ul>
 *   <li>A line for a product takes from stock without a state unless it names one (FM-ST-6), wherever it is stored, in
 *       the order of FM-S-4, expired stock included and without a hint.</li>
 *   <li>A line for an entry takes only from it, never from the next one. Such lines are served before those for a
 *       product; two lines for the same entry add up. An entry has one row, without an entered amount if the lines
 *       were entered in different units.</li>
 *   <li>A used up entry refuses booking and preview before anything else is checked: the client shows an old state. An
 *       amount that is not there refuses the booking only; the preview shows it.</li>
 * </ul>
 */
@Service
public class WithdrawalService {

    /** What a withdrawal may belong to for now; the other references have booking types of their own. */
    private static final Set<BookingReferenceType> REFERENCE_TYPES =
            Set.of(BookingReferenceType.RECIPE_STEP, BookingReferenceType.COOKING);

    private final StockLedger ledger;
    private final StockEntryRepository entries;
    private final RecordReferences references;
    private final WithdrawalPlanner planner;
    private final WithdrawalPreviews previews;
    private final BookingHeads heads;
    private final BookingTypeService bookingTypes;
    private final BookingKeyService keys;
    private final StockViews views;

    WithdrawalService(StockLedger ledger, StockEntryRepository entries, RecordReferences references,
            WithdrawalPlanner planner, WithdrawalPreviews previews, BookingHeads heads,
            BookingTypeService bookingTypes, BookingKeyService keys, StockViews views) {
        this.ledger = ledger;
        this.entries = entries;
        this.references = references;
        this.planner = planner;
        this.previews = previews;
        this.heads = heads;
        this.bookingTypes = bookingTypes;
        this.keys = keys;
        this.views = views;
    }

    /**
     * Books a withdrawal, all lines or none.
     *
     * @throws de.tiktak.grocman.common.error.ValidationException 400 with every violated rule
     * @throws de.tiktak.grocman.common.error.BusinessRuleException 422 {@code STOCK_ENTRY_CLOSED}, or
     *     {@code INSUFFICIENT_STOCK} / {@code STOCK_AMOUNT_EXCEEDED} with the available amounts
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION}
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BookingView book(WithdrawalDraft draft) {
        WithdrawalPlanner.Stock stock = lock(draft.lines());
        List<FieldViolation> violations = new ArrayList<>();
        BookingReference reference = reference(draft, violations);
        TransactionDraft transaction = heads.check(draft.type(), draft.head(), violations).belongingTo(reference);
        WithdrawalPlanner.Plan plan = planner.plan(draft.lines(), stock, true, violations);
        requireInStock(plan);
        return views.booking(ledger.book(transaction, changes(plan.lines())));
    }

    /**
     * What {@link #book} would book now, without booking. What is not there is shown as missing, and a line for a
     * product without an amount only shows what there is.
     */
    @Transactional(readOnly = true)
    public WithdrawalPreview preview(WithdrawalDraft draft) {
        List<FieldViolation> violations = new ArrayList<>();
        BookingHead head = draft.head();
        reference(draft, violations);
        if (head.keyId() != null) {
            heads.checkKey(draft.type(), head.keyId(), violations);
        }
        Instant occurredAt = heads.occurredAt(head, violations);
        WithdrawalPlanner.Plan plan = planner.plan(draft.lines(), read(draft.lines()), false, violations);
        KeyTag key = heads.proposedKey(draft.type(), head)
                .flatMap(id -> keys.findTags(List.of(id)).stream().findFirst()).orElse(null);
        return new WithdrawalPreview(occurredAt, key, bookingTypes.setup(draft.type()).required(),
                previews.lines(plan));
    }

    // --- reading ------------------------------------------------------------------------------------------------

    /**
     * Every booking locks the products of its entries first, so once all products of the request are locked (at once,
     * in the order of their ids) no entry of them appears, changes its amount or closes: only then the entries to
     * choose from are looked up, and locked and read by the ledger.
     */
    private WithdrawalPlanner.Stock lock(List<WithdrawalDraft.Line> lines) {
        Set<Long> named = WithdrawalPlanner.ids(lines, WithdrawalDraft.Line::stockEntryId);
        Set<Long> productIds = WithdrawalPlanner.ids(lines, WithdrawalDraft.Line::productId);
        Map<Long, Product> products = references.lockProducts(union(productIds, entries.findProductIds(named)));
        return new WithdrawalPlanner.Stock(products,
                ledger.lock(union(named, entries.findOpenIds(productIds))));
    }

    private WithdrawalPlanner.Stock read(List<WithdrawalDraft.Line> lines) {
        Set<Long> productIds = WithdrawalPlanner.ids(lines, WithdrawalDraft.Line::productId);
        return new WithdrawalPlanner.Stock(references.findProducts(productIds), entries.findWithReferencesByIdIn(
                union(WithdrawalPlanner.ids(lines, WithdrawalDraft.Line::stockEntryId),
                        entries.findOpenIds(productIds))));
    }

    private static Set<Long> union(Set<Long> first, Set<Long> second) {
        return Stream.concat(first.stream(), second.stream()).collect(Collectors.toSet());
    }

    // --- deciding -----------------------------------------------------------------------------------------------

    /** Type and id belong together. Nobody checks yet that the record exists: its module comes later. */
    private static @Nullable BookingReference reference(WithdrawalDraft draft, List<FieldViolation> violations) {
        BookingReferenceType type = draft.referenceType();
        Long id = draft.referenceId();
        if (type != null && !REFERENCE_TYPES.contains(type)) {
            violations.add(new FieldViolation("referenceType", ErrorCodes.FIELD_INVALID));
        }
        if ((type == null) != (id == null)) {
            violations.add(new FieldViolation(type == null ? "referenceType" : "referenceId",
                    ErrorCodes.FIELD_REQUIRED));
        }
        return type == null || id == null ? null : new BookingReference(type, id);
    }

    private void requireInStock(WithdrawalPlanner.Plan plan) {
        List<PlannedWithdrawal> missing = plan.lines().stream().filter(PlannedWithdrawal::isShort).toList();
        if (!missing.isEmpty()) {
            throw new WithdrawalRefusedException(missing, planner.availabilities(missing, plan.choice()));
        }
    }

    /** One row per entry (FM-BK-1), in the order of the lines and of FM-S-4. */
    private static List<EntryChange> changes(List<PlannedWithdrawal> lines) {
        Map<Long, PlannedWithdrawal.Portion> perEntry = new LinkedHashMap<>();
        lines.stream().flatMap(line -> line.portions().stream()).forEach(portion ->
                perEntry.merge(portion.entry().getId(), portion, PlannedWithdrawal.Portion::plus));
        return perEntry.values().stream().map(PlannedWithdrawal.Portion::toChange).toList();
    }
}
