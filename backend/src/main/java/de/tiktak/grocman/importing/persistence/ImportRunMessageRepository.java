package de.tiktak.grocman.importing.persistence;

import de.tiktak.grocman.importing.domain.ImportEntity;
import de.tiktak.grocman.importing.domain.ImportMessageLevel;
import de.tiktak.grocman.importing.domain.ImportRunMessage;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface ImportRunMessageRepository extends JpaRepository<ImportRunMessage, Long>,
        JpaSpecificationExecutor<ImportRunMessage> {

    /** The messages of a run; {@code null} means any. */
    default Page<ImportRunMessage> find(long runId, @Nullable ImportMessageLevel level,
            @Nullable ImportEntity entity, Pageable pageable) {
        return findAll((message, _, builder) -> {
            List<Predicate> conditions = new ArrayList<>();
            conditions.add(builder.equal(message.get("runId"), runId));
            if (level != null) {
                conditions.add(builder.equal(message.get("messageLevel"), level));
            }
            if (entity != null) {
                conditions.add(builder.equal(message.get("entity"), entity));
            }
            return builder.and(conditions.toArray(Predicate[]::new));
        }, pageable);
    }
}
