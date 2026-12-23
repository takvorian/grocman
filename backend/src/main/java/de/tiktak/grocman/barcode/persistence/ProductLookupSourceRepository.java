package de.tiktak.grocman.barcode.persistence;

import de.tiktak.grocman.barcode.domain.LookupPart;
import de.tiktak.grocman.barcode.domain.ProductLookupSource;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductLookupSourceRepository extends JpaRepository<ProductLookupSource, Long> {

    List<ProductLookupSource> findByProductIdOrderByPartAsc(long productId);

    @Modifying(flushAutomatically = true)
    @Query("delete from ProductLookupSource s where s.productId = :productId and s.part = :part")
    void deletePart(@Param("productId") long productId, @Param("part") LookupPart part);
}
