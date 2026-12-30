package de.tiktak.grocman.importing.api;

import de.tiktak.grocman.importing.domain.ImportStageKey;
import de.tiktak.grocman.importing.domain.ImportStageStatus;
import java.util.List;

/** A stage of a run with its counters; those of a running stage grow. */
public record ImportStageResponse(ImportStageKey stage, ImportStageStatus status, List<ImportCountsResponse> counts) {
}
