package de.tiktak.grocman.importing.persistence;

import de.tiktak.grocman.importing.domain.ImportAnswer;
import de.tiktak.grocman.importing.domain.ImportSource;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ImportAnswerRepository extends JpaRepository<ImportAnswer, Long> {

    List<ImportAnswer> findBySource(ImportSource source);
}
