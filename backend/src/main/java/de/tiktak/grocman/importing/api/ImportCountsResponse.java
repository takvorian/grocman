package de.tiktak.grocman.importing.api;

import de.tiktak.grocman.importing.domain.ImportEntity;

/**
 * Counters of one kind of records. In a preview: what a run would do.
 *
 * @param unchanged imported before, or recognised by its name, and equal
 * @param skipped left out: a message says why, or the behaviour SKIP leaves it as it is
 * @param failed read by a stage that failed; nothing of it is saved
 */
public record ImportCountsResponse(ImportEntity entity, int read, int created, int updated, int unchanged,
        int skipped, int failed) {
}
