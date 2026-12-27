package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.masterdata.domain.Location;
import de.tiktak.grocman.masterdata.domain.RecordReferences;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Where a part of an entry goes: an active location, or the one it is at, which may be inactive. */
@Component
class PartLocations {

    private final RecordReferences references;

    PartLocations(RecordReferences references) {
        this.references = references;
    }

    @Nullable Location find(String field, @Nullable Long id, StockEntry entry, List<FieldViolation> violations) {
        Location current = entry.getContent().location();
        return current.getId().equals(id) ? current : references.location(field, id, violations);
    }
}
