package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.domain.ReadCommitted;
import de.tiktak.grocman.common.domain.TimePrecision;
import de.tiktak.grocman.common.error.BusinessRuleException;
import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.masterdata.domain.RecordReferences;
import de.tiktak.grocman.masterdata.domain.ReferenceDeletions;
import de.tiktak.grocman.security.domain.CurrentUser;
import de.tiktak.grocman.stock.persistence.StockBookingRepository;
import de.tiktak.grocman.stock.persistence.StockEntryRepository;
import de.tiktak.grocman.stock.persistence.StockTransactionRepository;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.hibernate.LockMode;
import org.hibernate.Session;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The booking core: the only writer of stock entries, transactions and booking rows (FM-S-2, FM-BK-2;
 * {@code StockWritersTest}). A booking type is a service of its own with one {@code READ_COMMITTED} transaction:
 *
 * <ol>
 *   <li>lock: {@link #lock} for bookings on existing entries, {@link RecordReferences#lockProducts} for one that only
 *       creates entries. Products come first, then entries, both in the order of their ids. Nothing the booking
 *       decides on is read before.</li>
 *   <li>decide: check the request and work out one {@link EntryChange} per entry.</li>
 *   <li>{@link #book}: writes the transaction, the entries and one row per change, and publishes {@link StockBooked}
 *       for other modules.</li>
 * </ol>
 *
 * A row holds the content of its entry before and after ({@link EntryContent}), so {@link ReversalService} undoes every
 * booking type without knowing it.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
class StockLedger {

    /** The foreign keys to records that are not locked and may be deleted while the booking runs. */
    static final List<String> REFERENCE_FOREIGN_KEYS = List.of("fk_stock_entry_state", "fk_stock_entry_location",
            "fk_stock_entry_store", "fk_stock_entry_container_type", "fk_stock_transaction_key",
            "fk_stock_booking_unit", "fk_stock_booking_entered_unit", "fk_stock_booking_state_from",
            "fk_stock_booking_state_to", "fk_stock_booking_location_from", "fk_stock_booking_location_to",
            "fk_stock_booking_container_type_old", "fk_stock_booking_container_type_new",
            "fk_stock_booking_store_old", "fk_stock_booking_store_new");

    private final StockEntryRepository entries;
    private final StockTransactionRepository transactions;
    private final StockBookingRepository bookings;
    private final RecordReferences references;
    private final CurrentUser currentUser;
    private final EntityManager entityManager;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    StockLedger(StockEntryRepository entries, StockTransactionRepository transactions, StockBookingRepository bookings,
            RecordReferences references, CurrentUser currentUser, EntityManager entityManager, Clock clock,
            ApplicationEventPublisher events) {
        this.entries = entries;
        this.transactions = transactions;
        this.bookings = bookings;
        this.references = references;
        this.currentUser = currentUser;
        this.entityManager = entityManager;
        this.clock = clock;
        this.events = events;
    }

    /**
     * Locks the entries and their products until the end of the transaction and reads them as they are then, together
     * with everything their views show, so that a booking type loads nothing per entry (Q-NF-1).
     *
     * @return in the order of their ids; entries that do not exist are missing
     */
    List<StockEntry> lock(Collection<Long> entryIds) {
        ReadCommitted.require("Booking stock (FM-BK-1)");
        if (entryIds.isEmpty()) {
            return List.of();
        }
        Set<Long> ids = Set.copyOf(entryIds);
        references.lockProducts(entries.findProductIds(ids));
        List<StockEntry> locked = entries.findLockedByIdIn(ids);
        entries.findWithReferencesByIdIn(ids);
        return locked;
    }

    /**
     * Books one user action (FM-BK-1). The caller answers for the content of the changes; the ledger refuses what must
     * never happen to stock.
     *
     * @param changes at least one, at most one per entry
     * @throws BusinessRuleException 422 {@code STOCK_ENTRY_CLOSED}, {@code STOCK_AMOUNT_EXCEEDED}
     * @throws de.tiktak.grocman.common.error.ConflictException 409 {@code CONCURRENT_MODIFICATION} when a record the
     *     booking refers to was deleted meanwhile
     * @throws IllegalStateException when a changed entry was not locked
     * @throws IllegalArgumentException for a new entry without a positive amount
     */
    BookedTransaction book(TransactionDraft draft, List<EntryChange> changes) {
        ReadCommitted.require("Booking stock (FM-BK-1)");
        if (changes.isEmpty()) {
            throw new IllegalArgumentException("A transaction has at least one row");
        }
        changes.forEach(change -> requireAllowed(change, draft.reverses() != null));
        return ReferenceDeletions.translate(() -> write(draft, changes), REFERENCE_FOREIGN_KEYS);
    }

    /** An open entry with its content in another unit. */
    record Restatement(StockEntry entry, EntryContent content) {
    }

    /**
     * Restates open entries in another stock unit of their product (FM-U-6). That is no booking and leaves no row:
     * nothing happened to the stock. The caller answers for the contents and flushes.
     *
     * @param restated each entry at most once; the amounts are above 0
     * @throws IllegalStateException when an entry was not locked
     * @throws IllegalArgumentException for an entry that is closed or would be
     */
    void restate(List<Restatement> restated) {
        ReadCommitted.require("Changing a stock unit (FM-U-6)");
        Instant now = TimePrecision.toStored(clock.instant());
        for (Restatement next : restated) {
            requireLocked(next.entry());
            if (next.entry().isClosed() || next.content().amount().signum() <= 0) {
                throw new IllegalArgumentException("Another unit neither opens nor closes an entry (FM-U-6)");
            }
            next.entry().apply(next.content(), now);
        }
        entries.saveAll(restated.stream().map(Restatement::entry).toList());
    }

    /** An entry this transaction has booked before is locked as well: Hibernate then calls its lock {@code WRITE}. */
    private void requireLocked(StockEntry entry) {
        LockMode mode = entityManager.unwrap(Session.class).getCurrentLockMode(entry);
        if (mode != LockMode.PESSIMISTIC_WRITE && mode != LockMode.WRITE) {
            throw new IllegalStateException("Whoever changes entries locks them with lock()");
        }
    }

    private void requireAllowed(EntryChange change, boolean reversal) {
        switch (change) {
            case EntryChange.Create create -> {
                if (create.entry().content().amount().signum() <= 0) {
                    throw new IllegalArgumentException("A new stock entry has an amount (FM-S-2)");
                }
            }
            case EntryChange.Change changed -> {
                requireLocked(changed.entry());
                if (changed.entry().isClosed() && !reversal) {
                    throw new BusinessRuleException(ErrorCodes.STOCK_ENTRY_CLOSED);
                }
                requireNotNegative(changed.after());
            }
        }
    }

    private static void requireNotNegative(EntryContent content) {
        if (content.amount().signum() < 0) {
            throw new BusinessRuleException(ErrorCodes.STOCK_AMOUNT_EXCEEDED);
        }
    }

    private BookedTransaction write(TransactionDraft draft, List<EntryChange> changes) {
        Instant now = TimePrecision.toStored(clock.instant());
        StockTransaction transaction = transactions.save(new StockTransaction(draft,
                currentUser.currentUserId().orElse(null)));
        List<StockBooking> rows = bookings.saveAll(changes.stream()
                .map(change -> row(transaction, change, now)).toList());
        if (draft.reverses() != null) {
            draft.reverses().markReversedBy(transaction);
            transactions.save(draft.reverses());
        }
        bookings.flush();
        events.publishEvent(new StockBooked(transaction.getId(), ids(rows, row -> row.getProduct().getId()),
                ids(rows, row -> row.getStockEntry().getId())));
        return new BookedTransaction(transaction, rows);
    }

    private static Set<Long> ids(List<StockBooking> rows, Function<StockBooking, Long> id) {
        return rows.stream().map(id).collect(Collectors.toUnmodifiableSet());
    }

    private StockBooking row(StockTransaction transaction, EntryChange change, Instant now) {
        return switch (change) {
            case EntryChange.Create create -> {
                StockEntry entry = entries.save(new StockEntry(create.entry()));
                EntryContent origin = create.origin();
                yield new StockBooking(transaction, entry, true,
                        origin == null ? null : origin.withAmount(BigDecimal.ZERO), entry.getContent(),
                        create.entered());
            }
            case EntryChange.Change changed -> {
                StockEntry entry = changed.entry();
                EntryContent before = entry.getContent();
                entry.apply(changed.after(), now);
                entries.save(entry);
                yield new StockBooking(transaction, entry, false, before, changed.after(), changed.entered());
            }
        };
    }
}
