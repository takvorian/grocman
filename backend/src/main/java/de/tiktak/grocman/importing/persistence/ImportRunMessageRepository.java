package de.tiktak.grocman.importing.persistence;

import de.tiktak.grocman.importing.domain.ImportMessageLevel;
import de.tiktak.grocman.importing.domain.ImportRunMessage;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ImportRunMessageRepository extends JpaRepository<ImportRunMessage, Long> {

    Page<ImportRunMessage> findByRunId(long runId, Pageable pageable);

    Page<ImportRunMessage> findByRunIdAndMessageLevel(long runId, ImportMessageLevel messageLevel, Pageable pageable);
}
