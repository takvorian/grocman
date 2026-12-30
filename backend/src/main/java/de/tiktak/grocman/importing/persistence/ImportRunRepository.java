package de.tiktak.grocman.importing.persistence;

import de.tiktak.grocman.importing.domain.ImportRun;
import de.tiktak.grocman.importing.domain.ImportRunStatus;
import de.tiktak.grocman.importing.domain.ImportSource;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ImportRunRepository extends JpaRepository<ImportRun, Long> {

    List<ImportRun> findByStatus(ImportRunStatus status);

    Optional<ImportRun> findFirstBySourceAndOriginsCurrentTrueOrderByStartedAtDescIdDesc(ImportSource source);
}
