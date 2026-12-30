package de.tiktak.grocman.importing.persistence;

import de.tiktak.grocman.importing.domain.ImportRunStage;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ImportRunStageRepository extends JpaRepository<ImportRunStage, Long> {

    List<ImportRunStage> findByRunIdOrderByStagePosition(long runId);
}
