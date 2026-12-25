package de.tiktak.grocman.masterdata.persistence;

import de.tiktak.grocman.masterdata.domain.ProductPrice;
import de.tiktak.grocman.masterdata.domain.UsageCount;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductPriceRepository extends JpaRepository<ProductPrice, Long>,
        JpaSpecificationExecutor<ProductPrice> {

    /** With every referenced record shown, so that a history needs no query per entry. */
    @Override
    @EntityGraph(attributePaths = {"store", "unit", "packUnit", "productBarcode"})
    List<ProductPrice> findAll(Specification<ProductPrice> specification);

    Optional<ProductPrice> findByIdAndProductId(long id, long productId);

    List<ProductPrice> findByProductId(long productId);

    List<ProductPrice> findByProductBarcodeId(long productBarcodeId);

    /**
     * FM-PR-5: the last price that counts per product and unit it was recorded in (a product has several units only
     * after a change of its stock unit).
     */
    @Query("select p from ProductPrice p join fetch p.product product join fetch product.stockUnit "
            + "left join fetch p.store where product.id in :productIds "
            + "and product.kind <> de.tiktak.grocman.masterdata.domain.ProductKind.DISH and p.excluded = false "
            + "and not exists (select 1 from ProductPrice other where other.product = p.product "
            + "and other.unit = p.unit and other.excluded = false and (other.priceDate > p.priceDate "
            + "or other.priceDate = p.priceDate and other.id > p.id))")
    List<ProductPrice> findLatestPerUnit(@Param("productIds") Collection<Long> productIds);

    /** Likewise among the prices of one store. */
    @Query("select p from ProductPrice p join fetch p.product product join fetch product.stockUnit "
            + "join fetch p.store store where product.id in :productIds and store.id = :storeId "
            + "and product.kind <> de.tiktak.grocman.masterdata.domain.ProductKind.DISH and p.excluded = false "
            + "and not exists (select 1 from ProductPrice other where other.product = p.product "
            + "and other.store = p.store and other.unit = p.unit and other.excluded = false "
            + "and (other.priceDate > p.priceDate or other.priceDate = p.priceDate and other.id > p.id))")
    List<ProductPrice> findLatestPerUnitInStore(@Param("productIds") Collection<Long> productIds,
            @Param("storeId") long storeId);

    /** Prices per store. */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(p.store.id, count(p)) from ProductPrice p "
            + "where p.store.id in :ids group by p.store.id")
    List<UsageCount> countByStores(@Param("ids") Collection<Long> ids);

    /** Prices per unit, recorded in it or for a package in it; an entry using a unit twice counts once. */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(u.id, count(p)) from Unit u, ProductPrice p "
            + "where u.id in :ids and (p.unit.id = u.id or p.packUnit.id = u.id) group by u.id")
    List<UsageCount> countByUnits(@Param("ids") Collection<Long> ids);
}
