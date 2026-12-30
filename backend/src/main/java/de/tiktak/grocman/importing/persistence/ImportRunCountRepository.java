package de.tiktak.grocman.importing.persistence;

import de.tiktak.grocman.importing.domain.ImportRunCount;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ImportRunCountRepository extends JpaRepository<ImportRunCount, Long> {

    List<ImportRunCount> findByRunId(long runId);
}
