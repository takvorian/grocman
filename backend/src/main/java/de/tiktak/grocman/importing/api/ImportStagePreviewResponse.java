package de.tiktak.grocman.importing.api;

import de.tiktak.grocman.importing.domain.ImportStageKey;
import java.util.List;

/** What a stage of an import would do. */
public record ImportStagePreviewResponse(ImportStageKey stage, List<ImportCountsResponse> counts) {
}
