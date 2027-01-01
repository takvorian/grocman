package de.tiktak.grocman.stock.persistence;

import de.tiktak.grocman.masterdata.domain.ContainerTareUse;
import de.tiktak.grocman.masterdata.domain.Location;
import de.tiktak.grocman.masterdata.domain.Store;
import de.tiktak.grocman.masterdata.domain.UsageCount;
import de.tiktak.grocman.stock.domain.ClosedPackage;
import de.tiktak.grocman.stock.domain.StockEntry;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.hibernate.jpa.SpecHints;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

/** Stock entries. Only {@code StockLedger} and {@code StockEntryDetails} save them (FM-S-2). */
public interface StockEntryRepository extends JpaRepository<StockEntry, Long>, JpaSpecificationExecutor<StockEntry> {

    /** Longest wait for a lock in milliseconds; then 409 {@code CONCURRENT_MODIFICATION}. */
    String LOCK_TIMEOUT_MILLIS = "3000";

    /** With everything a row of the list shows, so that a page needs no query per entry. */
    @Override
    @EntityGraph(attributePaths = {"product", "product.stockUnit", "product.purchaseUnit", "product.consumeUnit",
        "content.state", "content.location", "content.containerType", "content.store"})
    Page<StockEntry> findAll(Specification<StockEntry> specification, Pageable pageable);

    /** Likewise for one entry. */
    @EntityGraph(attributePaths = {"product", "product.stockUnit", "product.purchaseUnit", "product.consumeUnit",
        "content.state", "content.location", "content.containerType", "content.store"})
    Optional<StockEntry> findWithReferencesById(long id);

    /** Likewise for several; entries already read keep their state and get the records they refer to. */
    @EntityGraph(attributePaths = {"product", "product.stockUnit", "product.purchaseUnit", "product.consumeUnit",
        "content.state", "content.location", "content.containerType", "content.store"})
    List<StockEntry> findWithReferencesByIdIn(Collection<Long> ids);

    /** The products of the entries, which never change. */
    @Query("select distinct e.product.id from StockEntry e where e.id in :ids")
    Set<Long> findProductIds(@Param("ids") Collection<Long> ids);

    /** The entries of the products that are in stock. */
    @Query("select e.id from StockEntry e where e.closedAt is null and e.product.id in :productIds")
    Set<Long> findOpenIds(@Param("productIds") Collection<Long> productIds);

    /** Those of the products that are in stock. */
    @Query("select distinct e.product.id from StockEntry e where e.closedAt is null and e.product.id in :productIds")
    Set<Long> findProductsInStock(@Param("productIds") Collection<Long> productIds);

    /** The products with an entry in stock that has a due date (D35). */
    @Query("select distinct e.product.id from StockEntry e where e.closedAt is null "
            + "and e.content.dueDate is not null")
    Set<Long> findProductsWithDueDate();

    /** The locations with these ids, whether or not one could choose them now. */
    @Query("select l from Location l where l.id in :ids")
    List<Location> findLocations(@Param("ids") Collection<Long> ids);

    /** The stores with these ids, whether or not one could choose them now. */
    @Query("select s from Store s where s.id in :ids")
    List<Store> findStores(@Param("ids") Collection<Long> ids);

    /** What the used-up entries of the products were bought with, each once (FM-U-6). */
    @Query("select distinct new de.tiktak.grocman.stock.domain.ClosedPackage(e.product.id, "
            + "e.content.productBarcodeId) from StockEntry e "
            + "where e.closedAt is not null and e.product.id in :productIds")
    List<ClosedPackage> findClosedPackages(@Param("productIds") Collection<Long> productIds);

    /** The entries locked for update, in the order of their ids (so that concurrent bookings cannot deadlock). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = SpecHints.HINT_SPEC_LOCK_TIMEOUT, value = LOCK_TIMEOUT_MILLIS))
    @Query("select e from StockEntry e where e.id in :ids order by e.id")
    List<StockEntry> findLockedByIdIn(@Param("ids") Collection<Long> ids);

    /** Entries per product, open and closed (FM-P-8). */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(e.product.id, count(e)) from StockEntry e "
            + "where e.product.id in :ids group by e.product.id")
    List<UsageCount> countByProducts(@Param("ids") Collection<Long> ids);

    /** Open entries per location (W08.1); closed ones are counted with their booking rows. */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(e.content.location.id, count(e)) "
            + "from StockEntry e where e.closedAt is null and e.content.location.id in :ids "
            + "group by e.content.location.id")
    List<UsageCount> countByLocations(@Param("ids") Collection<Long> ids);

    /** Open entries per state (FM-ST-2); closed ones are counted with their booking rows. */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(e.content.state.id, count(e)) "
            + "from StockEntry e where e.closedAt is null and e.content.state.id in :ids "
            + "group by e.content.state.id")
    List<UsageCount> countByStates(@Param("ids") Collection<Long> ids);

    /** Entries per container type (FM-CT-2). */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(e.content.containerType.id, count(e)) "
            + "from StockEntry e where e.content.containerType.id in :ids group by e.content.containerType.id")
    List<UsageCount> countByContainerTypes(@Param("ids") Collection<Long> ids);

    /** The products of the entries in stock in a container of this type with exactly this tare (W08.4). */
    @Query("select distinct e.product.id from StockEntry e where e.closedAt is null "
            + "and e.content.containerType.id = :typeId and e.content.tareWeight = :tareWeight")
    Set<Long> findProductIdsWithTare(@Param("typeId") long typeId, @Param("tareWeight") BigDecimal tareWeight);

    /** The entries of these products in stock in a container of this type with exactly this tare (W08.4). */
    @Query("select e.id from StockEntry e where e.closedAt is null and e.content.containerType.id = :typeId "
            + "and e.content.tareWeight = :tareWeight and e.product.id in :productIds")
    Set<Long> findOpenIdsWithTare(@Param("typeId") long typeId, @Param("tareWeight") BigDecimal tareWeight,
            @Param("productIds") Collection<Long> productIds);

    /** The entries in stock in a container of this type: with this tare, and with another one or none (W08.4). */
    @Query("select new de.tiktak.grocman.masterdata.domain.ContainerTareUse("
            + "coalesce(sum(case when e.content.tareWeight = :tareWeight then 1 else 0 end), 0), "
            + "coalesce(sum(case when e.content.tareWeight = :tareWeight then 0 else 1 end), 0)) "
            + "from StockEntry e where e.closedAt is null and e.content.containerType.id = :typeId")
    ContainerTareUse countTares(@Param("typeId") long typeId, @Param("tareWeight") BigDecimal tareWeight);

    /** Entries per store. */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(e.content.store.id, count(e)) "
            + "from StockEntry e where e.content.store.id in :ids group by e.content.store.id")
    List<UsageCount> countByStores(@Param("ids") Collection<Long> ids);
}
