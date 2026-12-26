package de.tiktak.grocman.masterdata.persistence;

import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.Unit;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface UnitRepository extends JpaRepository<Unit, Long>, JpaSpecificationExecutor<Unit> {

    boolean existsByNormalizedName(String normalizedName);

    boolean existsByNormalizedNameAndIdNot(String normalizedName, long id);

    boolean existsByNormalizedAbbreviation(String normalizedAbbreviation);

    boolean existsByNormalizedAbbreviationAndIdNot(String normalizedAbbreviation, long id);

    /** The unit created as {@code shipped} (unique by {@code uk_unit_shipped_unit}). */
    Optional<Unit> findByShippedUnit(ShippedUnit shipped);

    Optional<Unit> findByNormalizedAbbreviation(String normalizedAbbreviation);

    List<Unit> findByNormalizedAbbreviationIn(Collection<String> normalizedAbbreviations);
}
