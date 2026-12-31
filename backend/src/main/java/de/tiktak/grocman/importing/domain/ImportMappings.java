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
        ImportMapping mapping = noted(picture);
        mapping.follow(fileId, true);
        mapping.belongsTo(picture.productId(), picture.fileName());
        mappings.save(mapping);
    }

    /** Notes that a picture could not be fetched, in a transaction of its own. */
    void saveMissed(PictureTransfer.Picture picture, long turn) {
        ImportMapping mapping = noted(picture);
        mapping.missed(picture.fileName(), turn);
        mappings.save(mapping);
    }

    private ImportMapping noted(PictureTransfer.Picture picture) {
        return Optional.ofNullable(picture.mappingId()).flatMap(mappings::findById)
                .orElseGet(() -> ImportMapping.ofMissed(picture.ref()));
    }

    void save(NewOrigins origins) {
        Map<Long, NewOrigins.Moved> moved = origins.moved();
        for (ImportMapping known : mappings.findAllById(moved.keySet())) {
            NewOrigins.Moved now = moved.get(known.getId());
            known.follow(now.internalId(), now.created());
        }
        mappings.saveAll(origins.added());
    }
}
