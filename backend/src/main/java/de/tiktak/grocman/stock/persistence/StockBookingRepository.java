package de.tiktak.grocman.stock.persistence;

import de.tiktak.grocman.masterdata.domain.UsageCount;
import de.tiktak.grocman.stock.domain.StockBooking;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Booking rows. Only {@code StockLedger} saves them (FM-BK-2). */
public interface StockBookingRepository extends JpaRepository<StockBooking, Long> {

    /** The rows of a transaction in the order they were booked, with the records they show. */
    @EntityGraph(attributePaths = {"product", "unit", "enteredUnit", "before.state", "before.location",
        "before.containerType", "before.store", "after.state", "after.location", "after.containerType",
        "after.store"})
    @Query("select b from StockBooking b where b.transaction.id = :transactionId order by b.id")
    List<StockBooking> findByTransaction(@Param("transactionId") long transactionId);

    /** The entries a transaction changed. */
    @Query("select b.stockEntry.id from StockBooking b where b.transaction.id = :transactionId")
    Set<Long> findEntryIds(@Param("transactionId") long transactionId);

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
