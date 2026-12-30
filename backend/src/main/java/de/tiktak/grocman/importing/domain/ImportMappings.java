package de.tiktak.grocman.importing.domain;

import de.tiktak.grocman.importing.persistence.ImportMappingRepository;
import java.util.Map;
import java.util.Optional;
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

    /** Notes the picture a product has got, in the transaction it is attached in. */
    void savePicture(PictureTransfer.Picture picture, long fileId) {
        ImportMapping mapping = Optional.ofNullable(picture.mappingId()).flatMap(mappings::findById)
                .orElseGet(() -> new ImportMapping(ImportSource.GROCY, picture.ref().entity(),
                        picture.ref().externalId(), fileId, true));
        mapping.follow(fileId, true);
        mapping.belongsTo(picture.productId(), picture.fileName());
        mappings.save(mapping);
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
