package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.key.domain.ShippedKey;
import de.tiktak.grocman.masterdata.domain.InitialStock;
import de.tiktak.grocman.masterdata.domain.InitialStockBooker;
import de.tiktak.grocman.masterdata.domain.InitialStockType;
import de.tiktak.grocman.masterdata.domain.Product;
import de.tiktak.grocman.masterdata.domain.ProductBarcode;
import de.tiktak.grocman.masterdata.domain.PurchasePrices;
import de.tiktak.grocman.masterdata.domain.RecordReferences;
import de.tiktak.grocman.security.domain.CurrentUser;
import java.util.ArrayList;
import java.util.Collections;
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
    private final CurrentUser currentUser;

    InitialStockBooking(StockLedger ledger, RecordReferences references, PurchasePlanner planner, BookingHeads heads,
            PurchaseLinePrices prices, PurchasePrices priceEntries, CurrentUser currentUser) {
        this.ledger = ledger;
        this.references = references;
        this.planner = planner;
        this.heads = heads;
        this.prices = prices;
        this.priceEntries = priceEntries;
        this.currentUser = currentUser;
    }

    @Override
    public void check(Product unsaved, InitialStock stock, List<FieldViolation> violations) {
        TransactionDraft transaction = checkHead(stock, violations);
        String refusal = PurchasePlanner.refusalOf(unsaved);
        if (refusal != null) { // once: it is the product, not a line
            violations.add(new FieldViolation(InitialStock.LINES_FIELD, refusal));
            return;
        }
        planner.review(draft(UNSAVED, Collections.nCopies(stock.lines().size(), null), stock, transaction),
                InitialStockBooking::path, Map.of(UNSAVED, unsaved), transaction.occurredAt(), violations);
    }

    @Override
    public void book(Product product, List<@Nullable ProductBarcode> barcodes, InitialStock stock) {
        Map<Long, Product> products = references.lockProducts(List.of(product.getId()));
        List<FieldViolation> violations = new ArrayList<>();
        TransactionDraft transaction = checkHead(stock, violations);
        List<PlannedPurchaseLine> lines = planner.plan(draft(product.getId(), barcodes, stock, transaction),
                InitialStockBooking::path, products, transaction.occurredAt(), true, violations);
        BookedTransaction booked = ledger.book(transaction, lines.stream().map(PlannedPurchaseLine::toChange).toList());
        if (stock.type() == InitialStockType.PURCHASE) {
            priceEntries.record(booked.transaction().getId(), prices.paid(lines, transaction.occurredAt()));
        }
    }

    private static String path(int index) {
        return FieldPaths.element(InitialStock.LINES_FIELD, index);
    }

    private TransactionDraft checkHead(InitialStock stock, List<FieldViolation> violations) {
        List<FieldViolation> found = new ArrayList<>();
        Kind kind = kindOf(stock.type());
        TransactionDraft transaction = heads.check(kind.type(), new BookingHead(keyOf(stock, kind),
                stock.occurredAt(), stock.note(),
                BookingSource.of(currentUser.accessTokenId().isPresent(), stock.client())), found);
        found.forEach(violation -> violations.add(new FieldViolation(BOOKING_PATH + violation.field(),
                violation.code(), violation.args())));
        return transaction;
    }

    /** @param key what it says in the journal unless the request names another key */
    private record Kind(BookingType type, ShippedKey key) {
    }

    private static Kind kindOf(InitialStockType type) {
        return switch (type) {
            case INVENTORY -> new Kind(BookingType.INVENTORY, ShippedKey.INVENTORY_REASON_INITIAL_STOCK);
            case PURCHASE -> new Kind(BookingType.PURCHASE, ShippedKey.PURCHASE_KIND_INITIAL_STOCK);
        };
    }

    /**
     * FM-P-6: the shipped key "initial stock", whatever it is called now. Once it is inactive, deleted or its key type
     * belongs to another booking type, nothing is guessed: a wrong reason would stand in the journal for good.
     */
    private @Nullable Long keyOf(InitialStock stock, Kind kind) {
        return stock.keyId() == null ? heads.findOffered(kind.type(), kind.key()).orElse(null) : stock.keyId();
    }

    private static PurchaseDraft draft(long productId, List<@Nullable ProductBarcode> barcodes, InitialStock stock,
            TransactionDraft transaction) {
        List<PurchaseDraft.Line> lines = new ArrayList<>();
        for (int index = 0; index < stock.lines().size(); index++) {
            InitialStock.Line line = stock.lines().get(index);
            ProductBarcode barcode = barcodes.get(index);
            lines.add(new PurchaseDraft.Line(productId, barcode == null ? null : barcode.getId(), line.amount(),
                    line.unit(), line.locationId(), line.dueDate(), line.chillFrom(), line.price(), line.storeId(),
                    line.purchasedOn(), line.opened(), line.containerTypeId(), line.tareWeight(), line.note(),
                    line.freezingConfirmed()));
        }
        return new PurchaseDraft(new BookingHead(transaction.keyId(), transaction.occurredAt(), transaction.note(),
                transaction.source()), lines, stock.useDefaults());
    }
}
