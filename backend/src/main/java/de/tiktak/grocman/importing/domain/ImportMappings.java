package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.importing.persistence.ImportMappingRepository;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Where imported records came from (FM-IMP-1). Used inside the transaction of a stage or preview. */
@Component
class ImportMappings {

    private final ImportMappingRepository mappings;

    ImportMappings(ImportMappingRepository mappings) {
        this.mappings = mappings;
    }

    /** What is known about the records of one kind. */
    KnownOrigins of(ImportSource source, ImportEntity entity) {
        return new KnownOrigins(mappings.findBySourceAndEntity(source, entity));
    }

    /** @return whether there was anything to write */
    boolean save(NewOrigins origins) {
        Map<Long, NewOrigins.Moved> moved = origins.moved();
        for (ImportMapping known : mappings.findAllById(moved.keySet())) {
            NewOrigins.Moved now = moved.get(known.getId());
            known.follow(now.internalId(), now.created());
        }
        mappings.saveAll(origins.added());
        return !moved.isEmpty() || !origins.added().isEmpty();
    }
}
