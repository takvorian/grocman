package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.common.domain.UniqueViolations;
import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ConflictException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.common.error.NotFoundException;
import de.tiktak.grocman.common.error.ValidationException;
import de.tiktak.grocman.masterdata.domain.PurchasePrices;
import de.tiktak.grocman.stock.persistence.StockBookingRepository;
import de.tiktak.grocman.stock.persistence.StockTransactionRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reverses a transaction (FM-BK-3) with a counter-transaction that puts every entry back as its row says it was. It
 * works on the rows alone, so it is the same for every booking type: a changed entry gets its content before the
 * booking (a closed one is open again), a created one is closed with the amount 0. The prices of a purchase leave the
 * price history (FM-PR-2).
 */
@Service
public class ReversalService {

    /** The unique constraint behind "at most once". */
    static final String ONCE_CONSTRAINT = "uk_stock_transaction_reverses";

    private final StockLedger ledger;
    private final StockTransactionRepository transactions;
    private final StockBookingRepository bookings;
    private final BookingHeads heads;
    private final StockViews views;
    private final PurchasePrices prices;

    ReversalService(StockLedger ledger, StockTransactionRepository transactions, StockBookingRepository bookings,
            BookingHeads heads, StockViews views, PurchasePrices prices) {
        this.ledger = ledger;
        this.transactions = transactions;
        this.bookings = bookings;
        this.heads = heads;
        this.views = views;
        this.prices = prices;
    }

    /**
     * @throws NotFoundException 404 when there is no such transaction
     * @throws ValidationException 400 for the key (FM-BK-4)
     * @throws ConflictException 409 {@code ALREADY_REVERSED}, {@code CONCURRENT_MODIFICATION}
     * @throws BusinessRuleException 422 {@code REVERSAL_IMPORTED}, {@code REVERSAL_NOT_REVERSIBLE},
     *     {@code REVERSAL_UNIT_CHANGED}, {@code REVERSAL_BLOCKED}
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public BookingView reverse(long transactionId, BookingHead head) {
        Set<Long> entryIds = bookings.findEntryIds(transactionId);
        ledger.lock(entryIds);
        StockTransaction original = transactions.findById(transactionId)
                .orElseThrow(() -> new NotFoundException(ErrorCodes.NOT_FOUND));
        List<FieldViolation> violations = new ArrayList<>();
        TransactionDraft reversal = heads.check(BookingType.REVERSAL, head, violations).reversing(original);
        if (!violations.isEmpty()) {
            throw new ValidationException(violations);
        }
        List<StockBooking> rows = bookings.findByTransaction(transactionId);
        requireReversible(original, rows, entryIds);
        BookedTransaction booked = UniqueViolations.translate(
                () -> ledger.book(reversal, rows.stream().map(ReversalService::undone).toList()),
                ONCE_CONSTRAINT, () -> new ConflictException(ErrorCodes.ALREADY_REVERSED));
        if (original.getBookingType() == BookingType.PURCHASE) {
            prices.withdraw(transactionId); // FM-PR-2
        }
        return views.booking(booked);
    }

    private void requireReversible(StockTransaction original, List<StockBooking> rows, Set<Long> entryIds) {
        if (original.getSource().isImport()) {
            throw new BusinessRuleException(ErrorCodes.REVERSAL_IMPORTED);
        }
        if (original.getBookingType() == BookingType.REVERSAL) {
            throw new BusinessRuleException(ErrorCodes.REVERSAL_NOT_REVERSIBLE);
        }
        if (original.getReversedByTransactionId() != null) {
            throw new ConflictException(ErrorCodes.ALREADY_REVERSED);
        }
        requireUnchangedUnits(rows, row -> row.getUnit().equals(row.getProduct().getStockUnit()));
        List<StockTransaction> later = transactions.findBlocking(original.getId(), entryIds, BookingType.REVERSAL);
        if (!later.isEmpty()) {
            throw new ReversalBlockedException(later);
        }
        // A unit changed there and back leaves another amount where it was rounded or the conversion has changed.
        requireUnchangedUnits(rows, row -> row.getStockEntry().getContent().amount()
                .compareTo(row.getAfter().amount()) == 0);
    }

    /** FM-U-6: what a row says about its entry must still be in the unit, and of the amount, that the entry has. */
    private static void requireUnchangedUnits(List<StockBooking> rows, Predicate<StockBooking> unchanged) {
        rows.stream().filter(unchanged.negate()).findFirst().ifPresent(row -> {
            throw new BusinessRuleException(ErrorCodes.REVERSAL_UNIT_CHANGED, row.getProduct().getName());
        });
    }

    private static EntryChange undone(StockBooking row) {
        StockEntry entry = row.getStockEntry();
        EntryContent now = entry.getContent();
        EntryContent restored = row.isEntryCreated() ? now.withAmount(BigDecimal.ZERO)
                : now.restored(row.getBefore(), row.getAfter());
        return new EntryChange.Change(entry, restored, null);
    }
}
