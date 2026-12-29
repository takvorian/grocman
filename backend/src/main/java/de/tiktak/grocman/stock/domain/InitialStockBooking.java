package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.key.domain.ShippedKey;
import de.tiktak.grocman.masterdata.domain.BookedInitialStock;
import de.tiktak.grocman.masterdata.domain.InitialStock;
import de.tiktak.grocman.masterdata.domain.InitialStockBooker;
import de.tiktak.grocman.masterdata.domain.InitialStockPreview;
import de.tiktak.grocman.masterdata.domain.InitialStockType;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.ProductBarcode;
import de.tiktak.grocman.masterdata.domain.PurchasePrices;
import de.tiktak.grocman.masterdata.domain.RecordReferences;
import de.tiktak.grocman.masterdata.domain.UnitSummary;
import de.tiktak.grocman.security.domain.CurrentUser;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The initial stock of a new product (FM-P-6): planned like the lines of a purchase (FM-BK-7) and booked as one, or as
 * a correction that found the stock (FM-BK-16), which records no prices.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
class InitialStockBooking implements InitialStockBooker {

    private static final String BOOKING_PATH = InitialStock.BOOKING_FIELD + ".";
    /** Stands for the product until it has an id. */
    private static final long UNSAVED = 0;

    private final StockLedger ledger;
    private final RecordReferences references;
    private final PurchasePlanner planner;
    private final BookingHeads heads;
    private final PurchaseLinePrices prices;
    private final PurchasePrices priceEntries;
    private final StockAmounts amounts;
    private final CurrentUser currentUser;

    InitialStockBooking(StockLedger ledger, RecordReferences references, PurchasePlanner planner, BookingHeads heads,
            PurchaseLinePrices prices, PurchasePrices priceEntries, StockAmounts amounts,
            CurrentUser currentUser) {
        this.ledger = ledger;
        this.references = references;
        this.planner = planner;
        this.heads = heads;
        this.prices = prices;
        this.priceEntries = priceEntries;
        this.amounts = amounts;
        this.currentUser = currentUser;
    }

    @Override
    public void check(Product unsaved, InitialStock stock, boolean booking, List<FieldViolation> violations) {
        BookingHead head = head(stock);
        Instant occurredAt = booking ? checkHead(stock, head, violations).occurredAt()
                : previewHead(stock, head, violations).occurredAt();
        String refusal = PurchasePlanner.refusalOf(unsaved);
        if (refusal != null) { // once: it is the product, not a line
            violations.add(new FieldViolation(InitialStock.LINES_FIELD, refusal));
            return;
        }
        planner.review(draft(UNSAVED, Collections.nCopies(stock.lines().size(), null), stock, head),
                InitialStockBooking::path, Map.of(UNSAVED, unsaved), occurredAt, violations);
    }

    @Override
    public BookedInitialStock book(Product product, List<@Nullable ProductBarcode> barcodes, InitialStock stock) {
        Map<Long, Product> products = references.lockProducts(List.of(product.getId()));
        List<FieldViolation> violations = new ArrayList<>();
        BookingHead head = head(stock);
        TransactionDraft transaction = checkHead(stock, head, violations);
        List<PlannedPurchaseLine> lines = planner.plan(draft(product.getId(), barcodes, stock, head),
                InitialStockBooking::path, products, transaction.occurredAt(), true, violations);
        BookedTransaction booked = ledger.book(transaction, lines.stream().map(PlannedPurchaseLine::toChange).toList());
        if (stock.type() == InitialStockType.PURCHASE) {
            priceEntries.record(booked.transaction().getId(), prices.paid(lines, transaction.occurredAt()));
        }
        return new BookedInitialStock(booked.transaction().getId(), stock.type());
    }

    @Override
    public InitialStockPreview preview(Product product, List<@Nullable ProductBarcode> barcodes, InitialStock stock) {
        List<FieldViolation> violations = new ArrayList<>();
        BookingHead head = head(stock);
        PreviewHead shown = previewHead(stock, head, violations);
        List<PlannedPurchaseLine> lines = planner.plan(draft(product.getId(), barcodes, stock, head),
                InitialStockBooking::path, Map.of(product.getId(), product), shown.occurredAt(), false, violations);
        Iterator<StockAmount> described = amounts.describe(lines.stream().filter(line -> line.stockAmount() != null)
                .map(line -> new StockAmounts.Item(line.product(),
                        line.barcode() == null ? null : line.barcode().getId(), line.stockAmount())).toList())
                .iterator();
        return new InitialStockPreview(shown.occurredAt(), shown.key(), shown.keyRequired(), lines.stream()
                .map(line -> previewed(line, line.stockAmount() == null ? null : described.next())).toList());
    }

    private static InitialStockPreview.Line previewed(PlannedPurchaseLine line, @Nullable StockAmount amount) {
        return new InitialStockPreview.Line(line.amount(), line.unit() == null ? null : UnitSummary.of(line.unit()),
                amount == null ? null : previewed(amount), StockViews.location(line.location()), line.dueDate(),
                line.chillFrom(), line.purchasedOn(), line.price(), EntryPrice.shown(line.pricePerUnit()),
                StockViews.store(line.store()), line.openedOn() != null, line.openedOn(), line.frozenOn(),
                StockViews.containerType(line.containerType()), line.tareWeight(), line.note(),
                FreezerPassage.between(null, line.location()).isUnsuitableFor(line.product()));
    }

    private static InitialStockPreview.StockAmount previewed(StockAmount amount) {
        StockAmount.SecondAmount second = amount.second();
        return new InitialStockPreview.StockAmount(amount.amount(), amount.unit(),
                second == null ? null : second.amount(), second == null ? null : second.unit());
    }

    private static String path(int index) {
        return FieldPaths.element(InitialStock.LINES_FIELD, index);
    }

    private TransactionDraft checkHead(InitialStock stock, BookingHead head, List<FieldViolation> violations) {
        List<FieldViolation> found = new ArrayList<>();
        TransactionDraft transaction = heads.check(typeOf(stock.type()), head, found);
        addOnBooking(found, violations);
        return transaction;
    }

    /** What the booking would have: unlike a dialog, a creation never falls back to the default key. */
    private PreviewHead previewHead(InitialStock stock, BookingHead head, List<FieldViolation> violations) {
        List<FieldViolation> found = new ArrayList<>();
        PreviewHead preview = heads.preview(typeOf(stock.type()), head, found);
        addOnBooking(found, violations);
        return head.keyId() != null ? preview
                : new PreviewHead(preview.occurredAt(), null, preview.keyRequired());
    }

    private static void addOnBooking(List<FieldViolation> found, List<FieldViolation> violations) {
        found.forEach(violation -> violations.add(new FieldViolation(BOOKING_PATH + violation.field(),
                violation.code(), violation.args())));
    }

    private BookingHead head(InitialStock stock) {
        return new BookingHead(keyOf(stock, typeOf(stock.type())), stock.occurredAt(), stock.note(),
                BookingSource.of(currentUser.accessTokenId().isPresent(), stock.client()));
    }

    private static BookingType typeOf(InitialStockType type) {
        return switch (type) {
            case INVENTORY -> BookingType.INVENTORY;
            case PURCHASE -> BookingType.PURCHASE;
        };
    }

    /**
     * FM-P-6: the shipped key "initial stock", whatever it is called now. Once it is inactive, deleted or its key type
     * belongs to another booking type ({@code InitialStockKey.State}), nothing is guessed: a wrong
     * reason would stand in the journal for good.
     */
    private @Nullable Long keyOf(InitialStock stock, BookingType type) {
        return stock.keyId() != null ? stock.keyId()
                : ShippedKey.ofInitialStock(type).flatMap(key -> heads.findOffered(type, key)).orElse(null);
    }

    private static PurchaseDraft draft(long productId, List<@Nullable ProductBarcode> barcodes, InitialStock stock,
            BookingHead head) {
        List<PurchaseDraft.Line> lines = new ArrayList<>();
        for (int index = 0; index < stock.lines().size(); index++) {
            InitialStock.Line line = stock.lines().get(index);
            ProductBarcode barcode = barcodes.get(index);
            lines.add(new PurchaseDraft.Line(productId, barcode == null ? null : barcode.getId(), line.amount(),
                    line.unit(), line.locationId(), line.dueDate(), line.chillFrom(), line.price(), line.storeId(),
                    line.purchasedOn(), line.opened(), line.containerTypeId(), line.tareWeight(), line.note(),
                    line.freezingConfirmed()));
        }
        return new PurchaseDraft(head, lines, stock.useDefaults());
    }
}
