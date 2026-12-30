package de.tiktak.grocman.stock.persistence;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.masterdata.domain.Unit;
import de.tiktak.grocman.masterdata.domain.UsageCount;
import de.tiktak.grocman.stock.domain.BookingSource;
import de.tiktak.grocman.stock.domain.PurchaseDay;
import de.tiktak.grocman.stock.domain.StockBooking;
import de.tiktak.grocman.stock.domain.SyncedAmount;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Booking rows. Only {@code StockLedger} saves them (FM-BK-2). */
public interface StockBookingRepository extends JpaRepository<StockBooking, Long>, StockJournal {

    /** The rows of a transaction in the order they were booked, with the records they show. */
    @EntityGraph(attributePaths = {"product", "unit", "enteredUnit", "before.state", "before.location",
        "before.containerType", "before.store", "after.state", "after.location", "after.containerType",
        "after.store"})
    @Query("select b from StockBooking b where b.transaction.id = :transactionId order by b.id")
    List<StockBooking> findByTransaction(@Param("transactionId") long transactionId);

    /** The entries a transaction changed. */
    @Query("select b.stockEntry.id from StockBooking b where b.transaction.id = :transactionId")
    Set<Long> findEntryIds(@Param("transactionId") long transactionId);

    /** The rows of the journal with their transactions and the records they show, in no particular order (FM-BK-18). */
    @EntityGraph(attributePaths = {"transaction", "product", "unit", "enteredUnit", "before.state", "before.location",
        "after.state", "after.location"})
    @Query("select b from StockBooking b where b.id in :ids")
    List<StockBooking> findJournalRows(@Param("ids") Collection<Long> ids);

    /**
     * W04.2: the purchases of a product that still count, those of the latest day first, of one day the one recorded
     * last; without those whose day of purchase is not known ({@link #findPurchasesWithoutDay}).
     */
    @Query("select new de.tiktak.grocman.stock.domain.PurchaseDay(t.id, b.id, b.after.purchasedOn, t.occurredAt) "
            + "from StockBooking b join b.transaction t where b.product.id = :productId and t.bookingType = :purchase "
            + "and t.reversedByTransactionId is null and b.after.purchasedOn is not null "
            + "order by b.after.purchasedOn desc, b.id desc")
    List<PurchaseDay> findPurchasesByDay(@Param("productId") long productId, @Param("purchase") BookingType purchase,
            Limit limit);

    /** The latest moment of a purchase that still counts and whose day of purchase was left out. */
    @Query("select max(t.occurredAt) from StockBooking b join b.transaction t where b.product.id = :productId "
            + "and t.bookingType = :purchase and t.reversedByTransactionId is null and b.after.purchasedOn is null")
    Optional<Instant> findLastPurchaseWithoutDay(@Param("productId") long productId,
            @Param("purchase") BookingType purchase);

    /** The purchases whose day was left out, booked for {@code from} or later, the one recorded last first. */
    @Query("select new de.tiktak.grocman.stock.domain.PurchaseDay(t.id, b.id, b.after.purchasedOn, t.occurredAt) "
            + "from StockBooking b join b.transaction t where b.product.id = :productId and t.bookingType = :purchase "
            + "and t.reversedByTransactionId is null and b.after.purchasedOn is null "
            + "and t.occurredAt >= :from order by b.id desc")
    List<PurchaseDay> findPurchasesWithoutDay(@Param("productId") long productId,
            @Param("purchase") BookingType purchase, @Param("from") Instant from, Limit limit);

    /** Rows per transaction (W21.3). */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(b.transaction.id, count(b)) "
            + "from StockBooking b where b.transaction.id in :ids group by b.transaction.id")
    List<UsageCount> countByTransactions(@Param("ids") Collection<Long> ids);

    /**
     * FM-BK-3: which of these transactions cannot be reversed because of their entries: a later transaction that still
     * counts changed one of them (as {@code StockTransactionRepository.findBlocking} finds it), the product has
     * another stock unit now, or had one meanwhile and the entry came back with another amount (FM-U-6).
     */
    @Query("select distinct b.transaction.id from StockBooking b where b.transaction.id in :ids "
            + "and (b.unit.id <> b.product.stockUnit.id or b.stockEntry.content.amount <> b.after.amount "
            + "or exists (select later.id from StockBooking later "
            + "where later.stockEntry = b.stockEntry and later.transaction.id > b.transaction.id "
            + "and later.transaction.bookingType <> :reversal "
            + "and later.transaction.reversedByTransactionId is null))")
    Set<Long> findBlockedTransactions(@Param("ids") Collection<Long> ids, @Param("reversal") BookingType reversal);

    /**
     * FM-U-6: those of these closed entries whose last row is in another unit than the product has now. Their price is
     * one per unit of then: a changed stock unit converts only what is in stock.
     */
    @Query("select b.stockEntry.id from StockBooking b where b.stockEntry.id in :entryIds "
            + "and b.unit.id <> b.product.stockUnit.id and not exists (select later.id from StockBooking later "
            + "where later.stockEntry = b.stockEntry and later.id > b.id)")
    Set<Long> findClosedInAnotherUnit(@Param("entryIds") Collection<Long> entryIds);

    /** The units with these ids. */
    @Query("select u from Unit u where u.id in :ids")
    List<Unit> findUnits(@Param("ids") Collection<Long> ids);

    /**
     * FM-IMP-3: those of these entries on which something was booked that still counts and that did not come from
     * {@code sync}: neither a reversal nor reversed.
     */
    @Query("select distinct b.stockEntry.id from StockBooking b where b.stockEntry.id in :entryIds "
            + "and b.transaction.source <> :sync and b.transaction.bookingType <> :reversal "
            + "and b.transaction.reversedByTransactionId is null")
    Set<Long> findBookedOn(@Param("entryIds") Collection<Long> entryIds, @Param("sync") BookingSource sync,
            @Param("reversal") BookingType reversal);

    /** What {@code sync} has last made of these entries (FM-IMP-3). */
    @Query("select new de.tiktak.grocman.stock.domain.SyncedAmount(b.stockEntry.id, b.after.amount, b.unit.id) "
            + "from StockBooking b where b.stockEntry.id in :entryIds and b.transaction.source = :sync "
            + "and not exists (select later.id from StockBooking later where later.stockEntry = b.stockEntry "
            + "and later.transaction.source = :sync and later.id > b.id)")
    List<SyncedAmount> findLastSynced(@Param("entryIds") Collection<Long> entryIds,
            @Param("sync") BookingSource sync);

    /** Rows per product (FM-P-8). */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(b.product.id, count(b)) from StockBooking b "
            + "where b.product.id in :ids group by b.product.id")
    List<UsageCount> countByProducts(@Param("ids") Collection<Long> ids);

    /** Rows per unit, as stock unit or as the unit entered; a row with both counts once. */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(u.id, count(b)) from Unit u, StockBooking b "
            + "where u.id in :ids and (b.unit.id = u.id or b.enteredUnit.id = u.id) group by u.id")
    List<UsageCount> countByUnits(@Param("ids") Collection<Long> ids);

    /** Rows per location, before or after the booking. */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(l.id, count(b)) "
            + "from Location l, StockBooking b where l.id in :ids "
            + "and (b.before.location.id = l.id or b.after.location.id = l.id) group by l.id")
    List<UsageCount> countByLocations(@Param("ids") Collection<Long> ids);

    /** Rows per state, before or after the booking. */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(s.id, count(b)) from State s, StockBooking b "
            + "where s.id in :ids and (b.before.state.id = s.id or b.after.state.id = s.id) group by s.id")
    List<UsageCount> countByStates(@Param("ids") Collection<Long> ids);

    /**
     * Rows per container type, before or after the booking, whose entry has another one now: the entries that have it
     * are counted themselves, and the count is shown as the number of uses (W08.4).
     */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(c.id, count(b)) "
            + "from ContainerType c, StockBooking b join b.stockEntry e where c.id in :ids "
            + "and (b.before.containerType.id = c.id or b.after.containerType.id = c.id) "
            + "and (e.content.containerType.id is null or e.content.containerType.id <> c.id) group by c.id")
    List<UsageCount> countByContainerTypes(@Param("ids") Collection<Long> ids);

    /** Rows per store, before or after the booking, whose entry has another one or none now; as container types. */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(s.id, count(b)) "
            + "from Store s, StockBooking b join b.stockEntry e where s.id in :ids "
            + "and (b.before.store.id = s.id or b.after.store.id = s.id) "
            + "and (e.content.store.id is null or e.content.store.id <> s.id) group by s.id")
    List<UsageCount> countByStores(@Param("ids") Collection<Long> ids);
}
