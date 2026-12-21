package de.tiktak.grocman.masterdata.persistence;

import de.tiktak.grocman.masterdata.domain.NamedRecord;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.repository.NoRepositoryBean;

/** What every repository of a {@link NamedRecord} offers: lookups by comparison key and filtered lists. */
@NoRepositoryBean
public interface NamedRecordRepository<T extends NamedRecord> extends JpaRepository<T, Long>,
        JpaSpecificationExecutor<T> {

    boolean existsByNormalizedName(String normalizedName);

    boolean existsByNormalizedNameAndIdNot(String normalizedName, long id);
}
