package de.tiktak.grocman.importing.api;

import de.tiktak.grocman.importing.domain.ImportEntity;
import de.tiktak.grocman.importing.domain.ImportMessageLevel;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * A hint of a preview.
 *
 * @param entity absent when it is about the whole import
 * @param externalId number of the record in the source; absent, like {@code recordName}, when it is about no single one
 * @param recordName its name in the source
 * @param arguments as they stand in {@code text}
 * @param text in the language of the request
 * @param questionKey names the question of the preview when it is about its answer: a missing or an unusable one
 */
public record ImportHintResponse(ImportMessageLevel level, @Nullable ImportEntity entity,
        @Nullable String externalId, @Nullable String recordName, String code, List<String> arguments, String text,
        @Nullable String questionKey) {
}
