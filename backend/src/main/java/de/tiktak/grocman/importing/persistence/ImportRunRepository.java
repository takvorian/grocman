package de.tiktak.grocman.importing.persistence;

import de.tiktak.grocman.importing.domain.ImportRun;
import de.tiktak.grocman.importing.domain.ImportRunStatus;
import de.tiktak.grocman.importing.domain.ImportSource;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ImportRunRepository extends JpaRepository<ImportRun, Long> {

    List<ImportRun> findByStatus(ImportRunStatus status);

    /** The runs that say where the records known came from, the latest first. */
    @Query("""
            select r from ImportRun r
            where r.source = :source and (r.originsCurrent = true or r.originsMixed = true)
            order by r.startedAt desc, r.id desc""")
    List<ImportRun> findWithOrigins(ImportSource source, Limit limit);
}
