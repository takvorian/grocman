package de.tiktak.grocman.stock.domain;

import de.tiktak.grocman.common.error.ErrorCodes;
import de.tiktak.grocman.common.error.FieldViolation;
import de.tiktak.grocman.masterdata.domain.Location;
import de.tiktak.grocman.masterdata.domain.RecordReferences;
import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Where a part of an entry goes: an active location, or the one it is at, which may be inactive. */
@Component
class PartLocations {

    static final String LOCATION_FIELD = "locationId";

    private final RecordReferences references;

    PartLocations(RecordReferences references) {
        this.references = references;
    }

    @Nullable Location find(String field, @Nullable Long id, StockEntry entry, List<FieldViolation> violations) {
        Location current = entry.getContent().location();
        return current.getId().equals(id) ? current : references.location(field, id, violations);
    }

    /** Reads the locations a request names with one query. */
    void preload(Set<Long> ids) {
        references.preload(List.of(), new RecordReferences.Ids(ids, Set.of(), Set.of(), Set.of()));
    }

    /** Where the whole entry goes: nothing would move to where it is (FM-BK-11), so there is nothing to book. */
    @Nullable Location findOther(String field, long id, StockEntry entry, List<FieldViolation> violations) {
        if (entry.getContent().location().getId() == id) {
            violations.add(new FieldViolation(field, ErrorCodes.FIELD_SAME_LOCATION));
            return null;
        }
        return references.location(field, id, violations);
    }
}
