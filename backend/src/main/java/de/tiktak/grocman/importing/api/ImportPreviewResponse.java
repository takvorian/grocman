package de.tiktak.grocman.importing.api;

import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * Answer of {@code POST /api/v1/imports/grocy/preview} (W26.3).
 *
 * @param sourceVersion version of the Grocy that was read
 * @param sourceAddress address of the Grocy that was read
 * @param hints errors first, then warnings, then notes; at most 500
 * @param omittedHints how many more there are; absent when there are none
 */
public record ImportPreviewResponse(String sourceVersion, String sourceAddress,
        List<ImportStagePreviewResponse> stages, List<ImportHintResponse> hints, @Nullable Integer omittedHints,
        List<ImportQuestionResponse> questions) {
}
