package de.tiktak.grocman.stock.persistence;

import de.tiktak.grocman.common.domain.BookingType;
import de.tiktak.grocman.masterdata.domain.UsageCount;
import de.tiktak.grocman.stock.domain.StockTransaction;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Stock transactions. Only {@code StockLedger} saves them (FM-BK-2). */
public interface StockTransactionRepository extends JpaRepository<StockTransaction, Long> {

    /**
     * FM-BK-3: the transactions after {@code id} that changed one of these entries and still count, oldest first: not
     * reversed, and no reversals (one that undid a later booking left the entry as it was). Ids grow in the order of
     * the bookings on an entry, because they are drawn while the entry is locked.
     */
    @Query("select t from StockTransaction t where t.id > :id and t.bookingType <> :reversal "
            + "and t.reversedByTransactionId is null and exists (select b.id from StockBooking b "
            + "where b.transaction = t and b.stockEntry.id in :entryIds) order by t.id")
    List<StockTransaction> findBlocking(@Param("id") long id, @Param("entryIds") Collection<Long> entryIds,
            @Param("reversal") BookingType reversal);

    /** Who has booked, the latest accounts first (W21.1). */
    @Query("select distinct t.userId from StockTransaction t where t.userId is not null order by t.userId desc")
    List<Long> findUserIds(Limit limit);

    /** Transactions per key (FM-K-3). */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(t.keyId, count(t)) from StockTransaction t "
            + "where t.keyId in :ids group by t.keyId")
    List<UsageCount> countByKeys(@Param("ids") Collection<Long> ids);
}
