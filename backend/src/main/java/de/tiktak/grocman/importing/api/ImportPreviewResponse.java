package de.tiktak.grocman.importing.api;

import java.util.List;

/**
 * Answer of {@code POST /api/v1/imports/grocy/preview} (W26.3).
 *
 * @param sourceVersion version of the Grocy that was read
 */
public record ImportPreviewResponse(String sourceVersion, List<ImportStagePreviewResponse> stages,
        List<ImportHintResponse> hints, List<ImportQuestionResponse> questions) {
}
