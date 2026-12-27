package de.tiktak.grocman.masterdata.persistence;

import de.tiktak.grocman.masterdata.domain.NamedKey;
import de.tiktak.grocman.masterdata.domain.ShippedUnit;
import de.tiktak.grocman.masterdata.domain.Unit;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UnitRepository extends JpaRepository<Unit, Long>, JpaSpecificationExecutor<Unit> {

    boolean existsByNormalizedName(String normalizedName);

    boolean existsByNormalizedNameAndIdNot(String normalizedName, long id);

    boolean existsByNormalizedAbbreviation(String normalizedAbbreviation);

    boolean existsByNormalizedAbbreviationAndIdNot(String normalizedAbbreviation, long id);

    /** The unit created as {@code shipped} (unique by {@code uk_unit_shipped_unit}). */
    Optional<Unit> findByShippedUnit(ShippedUnit shipped);

    Optional<Unit> findByNormalizedAbbreviation(String normalizedAbbreviation);

    List<Unit> findByNormalizedAbbreviationIn(Collection<String> normalizedAbbreviations);

    /** The units whose name has one of these comparison keys. */
    @Query("select new de.tiktak.grocman.masterdata.domain.NamedKey(u.id, u.name, u.normalizedName, u.active) "
            + "from Unit u where u.normalizedName in :keys")
    List<NamedKey> findByNameKeys(@Param("keys") Collection<String> keys);

    /** The units whose abbreviation has one of these comparison keys. */
    @Query("select new de.tiktak.grocman.masterdata.domain.NamedKey(u.id, u.name, u.normalizedAbbreviation, u.active) "
            + "from Unit u where u.normalizedAbbreviation in :keys")
    List<NamedKey> findByAbbreviationKeys(@Param("keys") Collection<String> keys);

    /** Every active unit with the comparison key of its name. */
    @Query("select new de.tiktak.grocman.masterdata.domain.NamedKey(u.id, u.name, u.normalizedName, u.active) "
            + "from Unit u where u.active = true")
    List<NamedKey> findActiveNameKeys();
}
