package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.key.domain.BookingKeyService;
import de.tiktak.grocman.key.domain.BookingType;
import de.tiktak.grocman.key.domain.BookingTypeService;
import de.tiktak.grocman.key.domain.KeyTag;
import de.tiktak.grocman.masterdata.domain.PriceProposal;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.PurchasePrices;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import de.tiktak.grocman.masterdata.domain.RecordReferences;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Purchases (FM-BK-7): every line becomes a stock entry of its own. */
@Service
public class PurchaseService {

    private final StockLedger ledger;
    private final RecordReferences references;
    private final PurchasePlanner planner;
    private final BookingHeads heads;
    private final BookingTypeService bookingTypes;
    private final BookingKeyService keys;
    private final StockAmounts amounts;
    private final StockViews views;
    private final PurchaseLinePrices prices;
    private final PurchasePrices priceEntries;

    PurchaseService(StockLedger ledger, RecordReferences references, PurchasePlanner planner, BookingHeads heads,
            BookingTypeService bookingTypes, BookingKeyService keys, StockAmounts amounts, StockViews views,
            PurchaseLinePrices prices, PurchasePrices priceEntries) {
        this.ledger = ledger;
        this.references = references;
        this.planner = planner;
        this.heads = heads;
        this.bookingTypes = bookingTypes;
        this.keys = keys;
        this.amounts = amounts;
        this.views = views;
        this.prices = prices;
        this.priceEntries = priceEntries;
    }

    /**
     * Books a purchase, all lines or none, and records the prices paid in the price history (FM-PR-2).
     *
     * @throws de.tiktak.grocman.common.error.ValidationException 400 with every violated rule
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION}
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BookingView book(PurchaseDraft draft) {
        Map<Long, Product> products = references.lockProducts(productIds(draft));
        List<FieldViolation> violations = new ArrayList<>();
        TransactionDraft transaction = heads.check(BookingType.PURCHASE, draft.head(), violations);
        List<PlannedPurchaseLine> lines = planner.plan(draft, products, transaction.occurredAt(), true, violations);
        BookedTransaction booked = ledger.book(transaction, lines.stream().map(PlannedPurchaseLine::toChange).toList());
        priceEntries.record(booked.transaction().getId(), prices.paid(lines, transaction.occurredAt()));
        return views.booking(booked);
    }

    /**
     * What {@link #book} would book now, without booking; what is still missing is left out instead of refused. A price
     * that is missing is proposed beside the line, not filled in: the booking takes no price nobody has confirmed.
     */
    @Transactional(readOnly = true)
    public PurchasePreview preview(PurchaseDraft draft) {
        List<FieldViolation> violations = new ArrayList<>();
        BookingHead head = draft.head();
        if (head.keyId() != null) {
            heads.checkKey(BookingType.PURCHASE, head.keyId(), violations);
        }
        Instant occurredAt = heads.occurredAt(head, violations);
        List<PlannedPurchaseLine> lines = planner.plan(draft, references.findProducts(productIds(draft)), occurredAt,
                false, violations);
        KeyTag key = heads.proposedKey(BookingType.PURCHASE, head)
                .flatMap(id -> keys.findTags(List.of(id)).stream().findFirst()).orElse(null);
        return new PurchasePreview(occurredAt, key, bookingTypes.setup(BookingType.PURCHASE).required(),
                previewLines(lines, draft.useDefaults() ? prices.propose(lines)
                        : Collections.nCopies(lines.size(), null)));
    }

    private static List<Long> productIds(PurchaseDraft draft) {
        return draft.lines().stream().map(PurchaseDraft.Line::productId).toList();
    }

    private List<PurchasePreview.Line> previewLines(List<PlannedPurchaseLine> lines,
            List<@Nullable PriceProposal> proposed) {
        Iterator<StockAmount> described = amounts.describe(lines.stream().filter(line -> line.stockAmount() != null)
                .map(line -> new StockAmounts.Item(line.product(),
                        line.barcode() == null ? null : line.barcode().getId(), line.stockAmount())).toList())
                .iterator();
        Iterator<@Nullable PriceProposal> proposals = proposed.iterator();
        return lines.stream().map(line -> previewLine(line, line.stockAmount() == null ? null : described.next(),
                proposals.next())).toList();
    }

    private static PurchasePreview.Line previewLine(PlannedPurchaseLine line, @Nullable StockAmount stockAmount,
            @Nullable PriceProposal proposal) {
        return new PurchasePreview.Line(RecordRef.of(line.product()),
                line.barcode() == null ? null : line.barcode().getId(), line.amount(),
                line.unit() == null ? null : UnitSummary.of(line.unit()), stockAmount,
                StockViews.location(line.location()), line.dueDate(), line.chillFrom(), line.purchasedOn(),
                line.price(), EntryPrice.shown(line.pricePerUnit()), StockViews.store(line.store()),
                line.openedOn() != null, StockViews.containerType(line.containerType()), line.tareWeight(),
                line.note(), line.openedOn(), line.frozenOn(),
                FreezerPassage.between(null, line.location()).isUnsuitableFor(line.product()), proposal);
    }
}
