package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.BookingType;
import de.tiktak.grocman.key.domain.BookingTypeService;
import de.tiktak.grocman.key.domain.KeyTag;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.RecordReferences;
import de.tiktak.grocman.stock.persistence.StockEntryRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Corrections (FM-BK-16): the amount or the dates of an entry are set right, or stock that was found is entered. The
 * initial stock of a new product (FM-P-6) is a correction with found entries only.
 */
@Service
public class CorrectionService {

    private final StockLedger ledger;
    private final StockEntryRepository entries;
    private final RecordReferences references;
    private final CorrectionPlanner planner;
    private final CorrectionPreviews previews;
    private final BookingHeads heads;
    private final BookingTypeService bookingTypes;
    private final BookingKeyService keys;
    private final StockViews views;

    CorrectionService(StockLedger ledger, StockEntryRepository entries, RecordReferences references,
            CorrectionPlanner planner, CorrectionPreviews previews, BookingHeads heads,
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
     * Books a correction, all lines or none. A caller with a transaction of its own starts it as
     * {@code READ_COMMITTED}.
     *
     * @throws de.tiktak.grocman.common.error.ValidationException 400 with every violated rule
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION}, also when an entry
     *     is not as the user has seen it
     * @throws de.tiktak.grocman.common.error.BusinessRuleException 422 {@code STOCK_ENTRY_CLOSED}
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BookingView book(CorrectionDraft draft) {
        Set<Long> entryIds = entryIds(draft);
        Set<Long> productIds = productIds(draft);
        // Products before entries, all in one step: a second step could wait for a product while others wait for these.
        Set<Long> locked = new HashSet<>(productIds);
        locked.addAll(entryIds.isEmpty() ? Set.of() : entries.findProductIds(entryIds));
        Map<Long, Product> products = references.lockProducts(locked);
        Map<Long, StockEntry> corrected = byId(ledger.lock(entryIds));
        planner.check(draft, corrected);
        List<FieldViolation> violations = new ArrayList<>();
        TransactionDraft transaction = heads.check(BookingType.INVENTORY, draft.head(), violations);
        return views.booking(ledger.book(transaction, planner.plan(draft,
                new CorrectionPlanner.Records(corrected, products), transaction.occurredAt(), true, violations)));
    }

    /**
     * What {@link #book} would book now, without booking. Whatever does that refuses, this refuses as well, but a
     * missing key, a missing confirmation (FM-BK-12), and a missing amount, unit or location of stock that was found:
     * a form that is not filled in yet gets the proposals, as for a purchase.
     */
    @Transactional(readOnly = true)
    public CorrectionPreview preview(CorrectionDraft draft) {
        CorrectionPlanner.Records records = new CorrectionPlanner.Records(
                byId(entries.findWithReferencesByIdIn(entryIds(draft))), references.findProducts(productIds(draft)));
        planner.check(draft, records.entries());
        List<FieldViolation> violations = new ArrayList<>();
        BookingHead head = draft.head();
        if (head.keyId() != null) {
            heads.checkKey(BookingType.INVENTORY, head.keyId(), violations);
        }
        Instant occurredAt = heads.occurredAt(head, violations);
        List<EntryChange> changes = planner.plan(draft, records, occurredAt, false, violations);
        KeyTag key = heads.proposedKey(BookingType.INVENTORY, head)
                .flatMap(id -> keys.findTags(List.of(id)).stream().findFirst()).orElse(null);
        return new CorrectionPreview(occurredAt, key, bookingTypes.setup(BookingType.INVENTORY).required(),
                previews.of(changes));
    }

    private static Set<Long> entryIds(CorrectionDraft draft) {
        return draft.lines().stream().map(CorrectionPlanner::entryIdOf).filter(Objects::nonNull)
                .collect(Collectors.toSet());
    }

    private static Set<Long> productIds(CorrectionDraft draft) {
        return draft.lines().stream().filter(CorrectionDraft.Found.class::isInstance)
                .map(line -> ((CorrectionDraft.Found) line).entry().productId()).collect(Collectors.toSet());
    }

    private static Map<Long, StockEntry> byId(Collection<StockEntry> found) {
        return found.stream().collect(Collectors.toMap(StockEntry::getId, Function.identity()));
    }
}
