package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.key.domain.BookingType;
import de.tiktak.grocman.masterdata.domain.ContainerType;
import de.tiktak.grocman.masterdata.domain.Location;
import de.tiktak.grocman.masterdata.domain.State;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Bookings as the later booking types will make them (FM-BK-8 to FM-BK-15), so that the ledger and the reversal are
 * tested for all of them before they exist. Each method returns the id of its transaction and joins a transaction that
 * is already open.
 */
final class LedgerActions {

    private static final Instant BOOKED_AT = Instant.parse("2026-02-03T10:00:00Z");
    private static final LocalDate DAY = LocalDate.of(2026, 2, 3);

    private final StockLedger ledger;
    private final EntityManager entityManager;
    private final TransactionTemplate transactions;

    LedgerActions(StockLedger ledger, EntityManager entityManager, PlatformTransactionManager manager) {
        this.ledger = ledger;
        this.entityManager = entityManager;
        transactions = new TransactionTemplate(manager);
        transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
    }

    <T> T inTransaction(Supplier<T> action) {
        return transactions.execute(_ -> action.get());
    }

    private static TransactionDraft draft(BookingType type) {
        return new TransactionDraft(type, null, BOOKED_AT, BookingSource.SYSTEM, null,
                new BookingReference(BookingReferenceType.COOKING, 7), null);
    }

    private long book(BookingType type, EntryChange... changes) {
        return ledger.book(draft(type), Arrays.asList(changes)).transaction().getId();
    }

    private static EntryChange change(StockEntry entry, EntryContent after) {
        return new EntryChange.Change(entry, after, null);
    }

    private static EntryChange create(StockEntry origin, EntryContent content) {
        return new EntryChange.Create(new NewStockEntry(origin.getProduct(), content, origin.getStore(),
                origin.getProductBarcodeId(), origin.getNote(), null), origin.getContent(), null);
    }

    private StockEntry lock(long entryId) {
        return ledger.lock(List.of(entryId)).getFirst();
    }

    long consume(long entryId, String amount) {
        return inTransaction(() -> {
            StockEntry entry = lock(entryId);
            EntryContent content = entry.getContent();
            return book(BookingType.CONSUME, change(entry,
                    content.withAmount(content.amount().subtract(new BigDecimal(amount)))));
        });
    }

    /** FM-BK-8, FM-BK-9: a part is consumed or spoils at a time and for a reason; no reference. */
    long take(BookingType type, long entryId, String amount, Instant occurredAt, Long keyId) {
        return inTransaction(() -> {
            StockEntry entry = lock(entryId);
            EntryContent content = entry.getContent();
            return ledger.book(new TransactionDraft(type, keyId, occurredAt, BookingSource.SYSTEM, null, null, null),
                    List.of(change(entry, content.withAmount(content.amount().subtract(new BigDecimal(amount))))))
                    .transaction().getId();
        });
    }

    /** What cooking yields: a new entry with the price of another one. */
    long produce(long likeId, String amount) {
        return inTransaction(() -> {
            StockEntry like = lock(likeId);
            return book(BookingType.PRODUCE, create(like, like.getContent().withAmount(new BigDecimal(amount))));
        });
    }

    /** FM-BK-10, FM-BK-11: opens and moves the entry, with every date changed. */
    long openAndMove(long entryId, long locationId) {
        return inTransaction(() -> {
            StockEntry entry = lock(entryId);
            EntryContent old = entry.getContent();
            return book(BookingType.OPEN, change(entry, new EntryContent(old.amount(), old.state(),
                    entityManager.getReference(Location.class, locationId), DAY.plusDays(3), DAY, old.purchasedOn(),
                    old.pricePerUnit(), true, DAY, DAY, null, null)));
        });
    }

    /** FM-CT-2: the content goes into another container. */
    long refill(long entryId, long containerTypeId, String tareWeight) {
        return inTransaction(() -> {
            StockEntry entry = lock(entryId);
            return book(BookingType.INVENTORY, change(entry, entry.getContent().withContainer(
                    entityManager.getReference(ContainerType.class, containerTypeId), new BigDecimal(tareWeight))));
        });
    }

    /** Changes every field of {@link EntryContent}, more than any single booking type will. */
    long changeEverything(long entryId, long stateId, long locationId, long containerTypeId) {
        return inTransaction(() -> {
            StockEntry entry = lock(entryId);
            EntryContent old = entry.getContent();
            return book(BookingType.INVENTORY, change(entry, new EntryContent(old.amount().add(BigDecimal.ONE),
                    entityManager.getReference(State.class, stateId),
                    entityManager.getReference(Location.class, locationId), DAY.plusDays(30), DAY.plusDays(20),
                    DAY.minusDays(1), old.pricePerUnit().add(BigDecimal.ONE), !old.opened(), DAY, DAY.plusDays(1),
                    entityManager.getReference(ContainerType.class, containerTypeId),
                    old.tareWeight().add(BigDecimal.ONE))));
        });
    }

    /** What no booking type may do: a new entry with this amount. */
    long createWith(long originId, String amount) {
        return inTransaction(() -> {
            StockEntry origin = lock(originId);
            return book(BookingType.SPLIT, create(origin, origin.getContent().withAmount(new BigDecimal(amount))));
        });
    }

    /** FM-BK-13, FM-BK-15: a part becomes an entry of its own, in another state. */
    long splitOff(long entryId, String part, long stateId) {
        return inTransaction(() -> {
            StockEntry entry = lock(entryId);
            EntryContent old = entry.getContent();
            BigDecimal amount = new BigDecimal(part);
            EntryContent taken = new EntryContent(amount, entityManager.getReference(State.class, stateId),
                    old.location(), DAY.plusDays(9), null, old.purchasedOn(), old.pricePerUnit(), old.opened(),
                    old.openedOn(), old.frozenOn(), old.containerType(), old.tareWeight());
            return book(BookingType.STATE_CHANGE, change(entry, old.withAmount(old.amount().subtract(amount))),
                    create(entry, taken));
        });
    }

    /** FM-BK-14: everything goes into the first entry, with the average price; the others are closed. */
    long merge(long targetId, long sourceId) {
        return inTransaction(() -> {
            List<StockEntry> locked = ledger.lock(List.of(targetId, sourceId));
            StockEntry target = locked.stream().filter(entry -> entry.getId() == targetId).findFirst().orElseThrow();
            StockEntry source = locked.stream().filter(entry -> entry.getId() == sourceId).findFirst().orElseThrow();
            EntryContent into = target.getContent();
            EntryContent from = source.getContent();
            BigDecimal amount = into.amount().add(from.amount());
            BigDecimal price = into.amount().multiply(into.pricePerUnit())
                    .add(from.amount().multiply(from.pricePerUnit()))
                    .divide(amount, EntryPrice.SCALE, RoundingMode.HALF_UP);
            return book(BookingType.MERGE, change(target, new EntryContent(amount, into.state(), into.location(),
                    into.dueDate(), into.chillFrom(), into.purchasedOn(), price, into.opened(), into.openedOn(),
                    into.frozenOn(), into.containerType(), into.tareWeight())),
                    change(source, from.withAmount(BigDecimal.ZERO)));
        });
    }
}
