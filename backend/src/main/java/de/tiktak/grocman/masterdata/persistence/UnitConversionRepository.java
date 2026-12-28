package de.tiktak.grocman.masterdata.persistence;

import de.tiktak.grocman.masterdata.domain.ConversionScope;
import de.tiktak.grocman.masterdata.domain.UnitConversion;
import de.tiktak.grocman.masterdata.domain.UsageCount;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UnitConversionRepository extends JpaRepository<UnitConversion, Long>,
        JpaSpecificationExecutor<UnitConversion> {

    /** The conversions of one scope with their units (FM-U-3: one level of the conversion context). */
    @EntityGraph(attributePaths = {"fromUnit", "toUnit"})
    List<UnitConversion> findByScopeTypeAndScopeOwnerId(ConversionScope scope, long scopeOwnerId);

    /** The conversions of many owners of one scope with their units. */
    @EntityGraph(attributePaths = {"fromUnit", "toUnit"})
    List<UnitConversion> findByScopeTypeAndScopeOwnerIdIn(ConversionScope scope, Collection<Long> scopeOwnerIds);

    /** The conversions of these barcodes (FM-P-4: at most one each). */
    @Query("select c from UnitConversion c where c.productBarcode.id in :barcodeIds")
    List<UnitConversion> findByBarcodeIds(@Param("barcodeIds") Collection<Long> barcodeIds);

    /** The conversions of all barcodes of these products, with the barcodes and the units of the packages. */
    @Query("select c from UnitConversion c join fetch c.productBarcode b join fetch c.fromUnit "
            + "where b.product.id in :productIds order by c.id")
    List<UnitConversion> findOfBarcodesByProductIds(@Param("productIds") Collection<Long> productIds);

    /** The conversions of all barcodes of a product with their units. */
    @EntityGraph(attributePaths = {"fromUnit", "toUnit"})
    List<UnitConversion> findByProductBarcodeProductId(long productId);

    /** With the units, the product and the barcode with its product, so that a page needs no query per row. */
    @Override
    @EntityGraph(attributePaths = {"fromUnit", "toUnit", "product", "productBarcode", "productBarcode.product"})
    Page<UnitConversion> findAll(Specification<UnitConversion> specification, Pageable pageable);

    /** Whether the scope has a conversion for the unordered pair {@code lowUnitId < highUnitId} (FM-U-1). */
    boolean existsByScopeTypeAndScopeOwnerIdAndLowUnitIdAndHighUnitId(ConversionScope scope, long scopeOwnerId,
            long lowUnitId, long highUnitId);

    boolean existsByScopeTypeAndScopeOwnerIdAndLowUnitIdAndHighUnitIdAndIdNot(ConversionScope scope,
            long scopeOwnerId, long lowUnitId, long highUnitId, long id);

    /** Conversions per unit, counted where the unit is the smaller of the pair. */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(c.lowUnitId, count(c)) from UnitConversion c"
            + " where c.lowUnitId in :unitIds group by c.lowUnitId")
    List<UsageCount> countByLowUnit(@Param("unitIds") Collection<Long> unitIds);

    /** Conversions per unit, counted where the unit is the larger of the pair. */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(c.highUnitId, count(c)) from UnitConversion c"
            + " where c.highUnitId in :unitIds group by c.highUnitId")
    List<UsageCount> countByHighUnit(@Param("unitIds") Collection<Long> unitIds);
}
