package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.domain.BaseEntity;
import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.masterdata.domain.ContainerType;
import de.tiktak.grocman.masterdata.domain.Location;
import de.tiktak.grocman.masterdata.domain.State;
import de.tiktak.grocman.masterdata.domain.Store;
import jakarta.persistence.EntityManager;
import java.lang.reflect.RecordComponent;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Supplier;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.ReflectionUtils;

/**
 * Bookings as the later booking types will make them (FM-BK-8 to FM-BK-15), so that the ledger and the reversal are
 * tested for all of them before they exist. Each method returns the id of its transaction and joins a transaction that
 * is already open.
 */
public final class LedgerActions {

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

    /** For tests of other modules, which do not see the ledger. */
    public static LedgerActions of(ApplicationContext context) {
        return new LedgerActions(context.getBean(StockLedger.class), context.getBean(EntityManager.class),
                context.getBean(PlatformTransactionManager.class));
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
        return new EntryChange.Create(new NewStockEntry(origin.getProduct(), content, origin.getNote(), null),
                origin.getContent(), null);
    }

    private StockEntry lock(long entryId) {
        return ledger.lock(List.of(entryId)).getFirst();
    }

    public long consume(long entryId, String amount) {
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
                    old.pricePerUnit(), true, DAY, DAY, null, null, old.store(), old.productBarcodeId())));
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
    long changeEverything(long entryId, long stateId, long locationId, long containerTypeId, long storeId,
            long productBarcodeId) {
        return inTransaction(() -> {
            StockEntry entry = lock(entryId);
            EntryContent old = entry.getContent();
            return book(BookingType.INVENTORY, change(entry, new EntryContent(old.amount().add(BigDecimal.ONE),
                    entityManager.getReference(State.class, stateId),
                    entityManager.getReference(Location.class, locationId), DAY.plusDays(30), DAY.plusDays(20),
                    DAY.minusDays(1), old.pricePerUnit().add(BigDecimal.ONE), !old.opened(), DAY, DAY.plusDays(1),
                    entityManager.getReference(ContainerType.class, containerTypeId),
                    old.tareWeight().add(BigDecimal.ONE), entityManager.getReference(Store.class, storeId),
                    productBarcodeId)));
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
                    old.openedOn(), old.frozenOn(), old.containerType(), old.tareWeight(), old.store(),
                    old.productBarcodeId());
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
                    into.frozenOn(), into.containerType(), into.tareWeight(), into.store(), into.productBarcodeId())),
                    change(source, from.withAmount(BigDecimal.ZERO)));
        });
    }

    /** An entry like {@code originId}, as an import from another system makes it. */
    long imported(long originId, String externalRef) {
        return inTransaction(() -> {
            StockEntry origin = lock(originId);
            NewStockEntry entry = new NewStockEntry(origin.getProduct(), origin.getContent(), origin.getNote(),
                    externalRef);
            return ledger.book(draft(BookingType.PURCHASE), List.of(new EntryChange.Create(entry, null, null))).rows()
                    .getFirst().getStockEntry().getId();
        });
    }

    /** Buys as much again as an entry has, as an import does. */
    long bookedFrom(BookingSource source, long likeId) {
        return inTransaction(() -> ledger.book(new TransactionDraft(BookingType.PURCHASE, null, BOOKED_AT, source, null,
                null, null), List.of(create(lock(likeId), lock(likeId).getContent()))).transaction().getId());
    }

    /** FM-U-6: the entry has this amount in another unit. */
    void restate(long entryId, boolean locked, String amount) {
        inTransaction(() -> {
            StockEntry entry = locked ? lock(entryId) : entityManager.find(StockEntry.class, entryId);
            ledger.restate(List.of(new StockLedger.Restatement(entry,
                    entry.getContent().withAmount(new BigDecimal(amount)))));
            return entryId;
        });
    }

    /** Every component of the content of an entry, references by their ids. */
    Map<String, Object> fields(long entryId) {
        return inTransaction(() -> fields(entityManager.find(StockEntry.class, entryId)));
    }

    private static Map<String, Object> fields(StockEntry entry) {
        Map<String, Object> fields = new TreeMap<>();
        for (RecordComponent component : EntryContent.class.getRecordComponents()) {
            fields.put(component.getName(), comparable(ReflectionUtils.invokeMethod(component.getAccessor(),
                    entry.getContent())));
        }
        return fields;
    }

    /** The {@link #fields} and what no booking changes: product, note and the number of an import. */
    Map<String, Object> allFields(long entryId) {
        return inTransaction(() -> {
            StockEntry entry = entityManager.find(StockEntry.class, entryId);
            Map<String, Object> fields = fields(entry);
            fields.put("product", comparable(entry.getProduct()));
            fields.put("note", comparable(entry.getNote()));
            fields.put("externalRef", comparable(entry.getExternalRef()));
            return fields;
        });
    }

    private static Object comparable(Object value) {
        return switch (value) {
            case null -> "none";
            case BaseEntity record -> record.getId();
            case BigDecimal number -> number.stripTrailingZeros();
            default -> value;
        };
    }
}
