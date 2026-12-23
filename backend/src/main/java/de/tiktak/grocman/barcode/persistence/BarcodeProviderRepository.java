package de.tiktak.grocman.barcode.persistence;

import de.tiktak.grocman.barcode.domain.BarcodeProvider;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface BarcodeProviderRepository extends JpaRepository<BarcodeProvider, Long> {

    boolean existsByService(String service);

    boolean existsByNormalizedName(String normalizedName);

    boolean existsByNormalizedNameAndIdNot(String normalizedName, long id);

    /** The highest position, 0 without services. */
    @Query("select coalesce(max(p.sortOrder), 0) from BarcodeProvider p")
    int maxSortOrder();

    /** All services in the order they are asked. */
    List<BarcodeProvider> findAllByOrderBySortOrderAscIdAsc();
}
