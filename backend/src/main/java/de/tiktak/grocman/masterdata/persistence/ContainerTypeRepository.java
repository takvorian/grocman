package de.tiktak.grocman.masterdata.persistence;

import de.tiktak.grocman.masterdata.domain.ContainerType;
import de.tiktak.grocman.masterdata.domain.UsageCount;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ContainerTypeRepository extends JpaRepository<ContainerType, Long> {

    Page<ContainerType> findByActive(boolean active, Pageable pageable);

    List<ContainerType> findAllByOrderBySortOrderAscIdAsc();

    boolean existsByNormalizedName(String normalizedName);

    boolean existsByNormalizedNameAndIdNot(String normalizedName, long id);

    @Query("select coalesce(max(t.sortOrder), 0) from ContainerType t")
    int maxSortOrder();

    /** Container types per capacity unit. */
    @Query("select new de.tiktak.grocman.masterdata.domain.UsageCount(t.capacityUnit.id, count(t))"
            + " from ContainerType t where t.capacityUnit.id in :unitIds group by t.capacityUnit.id")
    List<UsageCount> countByCapacityUnit(@Param("unitIds") Collection<Long> unitIds);
}
