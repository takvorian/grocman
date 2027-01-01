package de.tiktak.grocman.importing.domain;

import java.util.Map;

/** A stage of a run or preview with what it counts, in the order of the kinds. */
public record ImportStageView(ImportStageKey stage, ImportStageStatus status,
        Map<ImportEntity, EntityCounts> counts) {
}
