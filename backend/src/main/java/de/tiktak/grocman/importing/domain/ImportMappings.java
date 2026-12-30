package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.importing.persistence.ImportMappingRepository;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Where imported records came from (FM-IMP-1). Used inside the transaction of a stage or preview. */
@Component
class ImportMappings {

    private final ImportMappingRepository mappings;

    ImportMappings(ImportMappingRepository mappings) {
        this.mappings = mappings;
    }

    /** The mappings of one kind, by the number of the record in the source. */
    Map<String, ImportMapping> of(ImportSource source, ImportEntity entity) {
        return mappings.findBySourceAndEntity(source, entity).stream()
                .collect(Collectors.toMap(ImportMapping::getExternalId, Function.identity()));
    }

    /**
     * Notes what a record of the source is in GrocMan.
     *
     * @param known the mapping it had, if any: it follows
     */
    void note(@Nullable ImportMapping known, ImportSource source, SourceRef record, long internalId,
            boolean created) {
        if (known == null) {
            mappings.save(new ImportMapping(source, record.entity(), record.externalId(), internalId, created));
        } else if (known.getInternalId() != internalId) {
            known.follow(internalId, created);
            mappings.save(known);
        }
    }
}
