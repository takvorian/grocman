package de.tiktak.grocman.masterdata.persistence;

import de.tiktak.grocman.masterdata.domain.ProductBarcode;
import de.tiktak.grocman.masterdata.domain.StoredBarcode;
import de.tiktak.grocman.masterdata.domain.UsageCount;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductBarcodeRepository extends JpaRepository<ProductBarcode, Long> {

    @EntityGraph(attributePaths = {"unit", "store"})
    Page<ProductBarcode> findPageByProductId(long productId, Pageable pageable);

    List<ProductBarcode> findByProductId(long productId);

    List<ProductBarcode> findByProductIdIn(Collection<Long> productIds);

    Optional<ProductBarcode> findByIdAndProductId(long id, long productId);

    List<ProductBarcode> findByNormalizedBarcodeIn(Collection<String> normalizedBarcodes);

    /** Every barcode, without loading anything it refers to. */
    @Query("select new de.tiktak.grocman.masterdata.domain.StoredBarcode(b.id, b.version, b.product.id, "
            + "b.normalizedBarcode, b.barcode, b.amount, u.id, s.id, b.lastPrice, b.note) from ProductBarcode b "
            + "left join b.unit u left join b.store s order by b.id")
    List<StoredBarcode> findStored();

    /** The barcode with everything a scan shows (FM-P-4: at most one). */
    @EntityGraph(attributePaths = {"unit", "store", "product", "product.stockUnit", "product.purchaseUnit",
        "product.consumeUnit"})
    Optional<ProductBarcode> findByNormalizedBarcode(String normalizedBarcode);

    /** Barcodes per unit of their content. */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(b.unit.id, count(b)) from ProductBarcode b "
            + "where b.unit.id in :ids group by b.unit.id")
    List<UsageCount> countByUnits(@Param("ids") Collection<Long> ids);

    /** Barcodes per store. */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(b.store.id, count(b)) from ProductBarcode b "
            + "where b.store.id in :ids group by b.store.id")
    List<UsageCount> countByStores(@Param("ids") Collection<Long> ids);
}
