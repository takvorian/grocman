package de.tiktak.grocman.masterdata.persistence;

import de.tiktak.grocman.masterdata.domain.NamedKey;
import de.tiktak.grocman.masterdata.domain.NamedRecord;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.NoRepositoryBean;
import org.springframework.data.repository.query.Param;

/** What every repository of a {@link NamedRecord} offers: lookups by comparison key and filtered lists. */
@NoRepositoryBean
public interface NamedRecordRepository<T extends NamedRecord> extends JpaRepository<T, Long>,
        JpaSpecificationExecutor<T> {

    boolean existsByNormalizedName(String normalizedName);

    boolean existsByNormalizedNameAndIdNot(String normalizedName, long id);

    /** Number and name of every active record. */
    @Query("select new de.tiktak.grocman.masterdata.domain.RecordRef(r.id, r.name) from #{#entityName} r "
            + "where r.active = true")
    List<RecordRef> findActiveNames();

    /** The records with these comparison keys. */
    @Query("select new de.tiktak.grocman.masterdata.domain.NamedKey(r.id, r.name, r.normalizedName, r.active) "
            + "from #{#entityName} r where r.normalizedName in :keys")
    List<NamedKey> findByNameKeys(@Param("keys") Collection<String> keys);

    /** Every active record with its comparison key. */
    @Query("select new de.tiktak.grocman.masterdata.domain.NamedKey(r.id, r.name, r.normalizedName, r.active) "
            + "from #{#entityName} r where r.active = true")
    List<NamedKey> findActiveNameKeys();
}
