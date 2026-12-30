package de.tiktak.grocman.importing.domain;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * What a run would do (W26.3). Nothing of it is kept.
 *
 * @param sourceVersion version of the source it was made from
 * @param sourceAddress where it was read from
 * @param hints the weightiest first, at most {@value #MAX_HINTS}
 * @param omittedHints how many more there are
 */
public record ImportPreview(String sourceVersion, String sourceAddress, List<StagePreview> stages,
        List<ImportNotice> hints, int omittedHints, List<ImportQuestion> questions) {

    /** Thousands of records can each have one, and nobody reads them all. */
    static final int MAX_HINTS = 500;

    /** @param hints all, in the order of reading */
    static ImportPreview of(GrocyVersion version, String address, List<StagePreview> stages,
            List<ImportNotice> hints, List<ImportQuestion> questions) {
        List<ImportNotice> shown = hints.stream().sorted(Comparator.comparing(ImportNotice::level).reversed())
                .limit(MAX_HINTS).toList();
        return new ImportPreview(version.toString(), address, stages, shown, hints.size() - shown.size(), questions);
    }

    /** What one stage would do. */
    public record StagePreview(ImportStageKey stage, Map<ImportEntity, EntityCounts> counts) {
    }
}
