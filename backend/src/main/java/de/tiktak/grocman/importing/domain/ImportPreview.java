package de.tiktak.grocman.importing.domain;

import java.util.List;

/**
 * What a run would do (W26.3). Nothing of it is kept.
 *
 * @param sourceVersion version of the source it was made from
 */
public record ImportPreview(String sourceVersion, List<StagePreview> stages, List<ImportNotice> hints,
        List<ImportQuestion> questions) {

    /** What one stage would do. */
    public record StagePreview(ImportStageKey stage, java.util.Map<ImportEntity, EntityCounts> counts) {
    }
}
