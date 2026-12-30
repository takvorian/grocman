package de.tiktak.grocman.masterdata.persistence;

import de.tiktak.grocman.masterdata.domain.BarcodePriceDay;
import de.tiktak.grocman.masterdata.domain.LatestPrice;
import de.tiktak.grocman.masterdata.domain.CountedPackage;
import de.tiktak.grocman.masterdata.domain.PriceDay;
import de.tiktak.grocman.masterdata.domain.ProductPrice;
import de.tiktak.grocman.masterdata.domain.StoreBarcodeDay;
import de.tiktak.grocman.masterdata.domain.StorePriceDay;
import de.tiktak.grocman.masterdata.domain.UsageCount;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductPriceRepository extends JpaRepository<ProductPrice, Long>,
        JpaSpecificationExecutor<ProductPrice> {

    /** FM-PR-4, FM-PR-8: no outliers, no dishes. */
    String NO_OUTLIERS = "and p.excluded = false "
            + "and product.kind <> de.tiktak.grocman.masterdata.domain.ProductKind.DISH ";
    /** Likewise; and the store, if one is asked for. */
    String COUNTING = NO_OUTLIERS + "and (:storeId is null or p.store.id = :storeId) ";
    /** What a last price shows. */
    String WITH_REFERENCES = "select p from ProductPrice p join fetch p.product product "
            + "join fetch product.stockUnit join fetch p.packUnit left join fetch p.store ";

    /** With every referenced record shown, so that a history needs no query per entry. */
    @Override
    @EntityGraph(attributePaths = {"store", "unit", "packUnit", "productBarcode"})
    List<ProductPrice> findAll(Specification<ProductPrice> specification);

    Optional<ProductPrice> findByIdAndProductId(long id, long productId);

    List<ProductPrice> findByProductId(long productId);

    List<ProductPrice> findByProductBarcodeId(long productBarcodeId);

    /** FM-P-4: the stock units the prices of these barcodes were recorded in, whether they count or not. */
    @Query("select distinct new de.tiktak.grocman.masterdata.domain.CountedPackage(p.productBarcode.id, p.unit.id) "
            + "from ProductPrice p where p.productBarcode.id in :barcodeIds")
    List<CountedPackage> findCountedPackages(@Param("barcodeIds") Collection<Long> barcodeIds);

    /**
     * FM-PR-5: the latest day with a price that counts, per product and unit it was recorded in (a product has several
     * units only after a change of its stock unit). With {@link #findLastOfDays} it finds the last price in grouped
     * queries, whose effort grows with the number of prices and not with its square.
     *
     * @param storeId {@code null}: of any store or none
     */
    @Query("select new de.tiktak.grocman.masterdata.domain.PriceDay(product.id, p.unit.id, max(p.priceDate)) "
            + "from ProductPrice p join p.product product where product.id in :productIds " + COUNTING
            + "group by product.id, p.unit.id")
    List<PriceDay> findLatestDays(@Param("productIds") Collection<Long> productIds,
            @Param("storeId") @Nullable Long storeId);

    /** The price recorded last on each of {@code dates}, likewise. */
    @Query("select new de.tiktak.grocman.masterdata.domain.LatestPrice(product.id, p.unit.id, p.priceDate, max(p.id)) "
            + "from ProductPrice p join p.product product where product.id in :productIds "
            + "and p.priceDate in :dates " + COUNTING + "group by product.id, p.unit.id, p.priceDate")
    List<LatestPrice> findLastOfDays(@Param("productIds") Collection<Long> productIds,
            @Param("dates") Collection<LocalDate> dates, @Param("storeId") @Nullable Long storeId);

    /** FM-PR-5: like {@link #findLatestDays}, for each of some stores. */
    @Query("select new de.tiktak.grocman.masterdata.domain.StorePriceDay(product.id, p.store.id, p.unit.id, "
            + "max(p.priceDate)) from ProductPrice p join p.product product where product.id in :productIds "
            + "and p.store.id in :storeIds " + NO_OUTLIERS + "group by product.id, p.store.id, p.unit.id")
    List<StorePriceDay> findLatestDaysAtStores(@Param("productIds") Collection<Long> productIds,
            @Param("storeIds") Collection<Long> storeIds);

    /** The prices that count of some products at some stores on some days. */
    @Query(WITH_REFERENCES + "where product.id in :productIds and p.store.id in :storeIds and p.priceDate in :dates "
            + NO_OUTLIERS)
    List<ProductPrice> findAtStoresOnDays(@Param("productIds") Collection<Long> productIds,
            @Param("storeIds") Collection<Long> storeIds, @Param("dates") Collection<LocalDate> dates);

    /** FM-PR-5: like {@link #findLatestDaysAtStores}, of some barcodes instead of whole products. */
    @Query("select new de.tiktak.grocman.masterdata.domain.StoreBarcodeDay(p.productBarcode.id, p.store.id, "
            + "p.unit.id, max(p.priceDate)) from ProductPrice p join p.product product "
            + "where p.productBarcode.id in :barcodeIds and p.store.id in :storeIds " + NO_OUTLIERS
            + "group by p.productBarcode.id, p.store.id, p.unit.id")
    List<StoreBarcodeDay> findLatestDaysOfBarcodesAtStores(@Param("barcodeIds") Collection<Long> barcodeIds,
            @Param("storeIds") Collection<Long> storeIds);

    /** The prices that count of some barcodes at some stores on some days. */
    @Query(WITH_REFERENCES + "where p.productBarcode.id in :barcodeIds and p.store.id in :storeIds "
            + "and p.priceDate in :dates " + NO_OUTLIERS)
    List<ProductPrice> findOfBarcodesAtStoresOnDays(@Param("barcodeIds") Collection<Long> barcodeIds,
            @Param("storeIds") Collection<Long> storeIds, @Param("dates") Collection<LocalDate> dates);

    /** The prices recorded by a purchase (FM-PR-2). */
    @EntityGraph(attributePaths = "productBarcode")
    List<ProductPrice> findByStockTransactionId(long stockTransactionId);

    /** FM-P-4: the latest day on which a package of each barcode was bought, outliers left out. */
    @Query("select new de.tiktak.grocman.masterdata.domain.BarcodePriceDay(p.productBarcode.id, max(p.priceDate)) "
            + "from ProductPrice p where p.productBarcode.id in :barcodeIds and p.barcodePrice is not null "
            + "and p.excluded = false group by p.productBarcode.id")
    List<BarcodePriceDay> findLatestDaysOfBarcodes(@Param("barcodeIds") Collection<Long> barcodeIds);

    /** The entry of a barcode recorded last, excluded or not; 0 without one. */
    @Query("select coalesce(max(p.id), 0) from ProductPrice p where p.productBarcode.id = :barcodeId")
    long findLastIdOfBarcode(@Param("barcodeId") long barcodeId);

    /** The purchases of the barcodes on some days, likewise. */
    @Query("select p from ProductPrice p where p.productBarcode.id in :barcodeIds and p.barcodePrice is not null "
            + "and p.excluded = false and p.priceDate in :dates")
    List<ProductPrice> findOfBarcodes(@Param("barcodeIds") Collection<Long> barcodeIds,
            @Param("dates") Collection<LocalDate> dates);

    /** Every price that counts, of some products. */
    @Query(WITH_REFERENCES + "where product.id in :productIds " + COUNTING)
    List<ProductPrice> findCounting(@Param("productIds") Collection<Long> productIds,
            @Param("storeId") @Nullable Long storeId);

    @Query(WITH_REFERENCES + "where p.id in :ids")
    List<ProductPrice> findWithReferences(@Param("ids") Collection<Long> ids);

    /** Prices per store. */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(p.store.id, count(p)) from ProductPrice p "
            + "where p.store.id in :ids group by p.store.id")
    List<UsageCount> countByStores(@Param("ids") Collection<Long> ids);

    /** Prices per unit, recorded in it or for a package in it; an entry using a unit twice counts once. */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(u.id, count(p)) from Unit u, ProductPrice p "
            + "where u.id in :ids and (p.unit.id = u.id or p.packUnit.id = u.id) group by u.id")
    List<UsageCount> countByUnits(@Param("ids") Collection<Long> ids);
}
