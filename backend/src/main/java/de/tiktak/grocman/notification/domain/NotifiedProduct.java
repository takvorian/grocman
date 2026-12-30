package de.tiktak.grocman.notification.domain;

import de.tiktak.grocman.masterdata.domain.DueType;
import de.tiktak.grocman.masterdata.domain.RecordRef;
import org.jspecify.annotations.Nullable;

/**
 * A product something is reported about.
 *
 * @param chillLocationId its consume location if that is active and cools (FM-CH-4), else {@code null}
 */
public record NotifiedProduct(long id, String name, DueType dueType, @Nullable Long chillLocationId,
        @Nullable String chillLocationName) {

    RecordRef ref() {
        return new RecordRef(id, name);
    }

    @Nullable RecordRef chillLocation() {
        return chillLocationId == null ? null : new RecordRef(chillLocationId, chillLocationName);
    }
}
