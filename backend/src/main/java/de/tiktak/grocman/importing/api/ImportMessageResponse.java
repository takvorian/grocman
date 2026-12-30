package de.tiktak.grocman.importing.api;

import de.tiktak.grocman.importing.domain.ImportEntity;
import de.tiktak.grocman.importing.domain.ImportMessageLevel;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A message of the log of a run (FM-IMP-5).
 *
 * @param entity absent, like {@code externalId} and {@code recordName}, when it is about no single record
 * @param externalId number of the record in the source
 * @param recordName its name in the source
 * @param arguments as they stand in {@code text}
 * @param text in the language of the request
 */
public record ImportMessageResponse(long id, ImportMessageLevel level, @Nullable ImportEntity entity,
        @Nullable String externalId, @Nullable String recordName, String code, List<String> arguments, String text) {
}
