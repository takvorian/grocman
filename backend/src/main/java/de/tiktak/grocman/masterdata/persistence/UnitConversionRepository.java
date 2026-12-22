package de.tiktak.grocman.masterdata.persistence;

import de.tiktak.grocman.masterdata.domain.ConversionScope;
import de.tiktak.grocman.masterdata.domain.UnitConversion;
import de.tiktak.grocman.masterdata.domain.UsageCount;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UnitConversionRepository extends JpaRepository<UnitConversion, Long>,
        JpaSpecificationExecutor<UnitConversion> {

    /** The conversions of one scope (FM-U-3: one level of the conversion context). */
    List<UnitConversion> findByScopeTypeAndScopeOwnerId(ConversionScope scope, long scopeOwnerId);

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
