package de.tiktak.grocman.importing.persistence;

import de.tiktak.grocman.importing.domain.ImportEntity;
import de.tiktak.grocman.importing.domain.ImportMapping;
import de.tiktak.grocman.importing.domain.ImportSource;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ImportMappingRepository extends JpaRepository<ImportMapping, Long> {

    boolean existsBySource(ImportSource source);

    List<ImportMapping> findBySourceAndEntity(ImportSource source, ImportEntity entity);

    Optional<ImportMapping> findBySourceAndEntityAndExternalId(ImportSource source, ImportEntity entity,
            String externalId);
}
