package de.tiktak.grocman.i18n.domain;

/**
 * Outcome of an import (W25.4).
 *
 * @param changed texts created or changed
 * @param unchanged texts equal to the current text
 * @param skipped empty texts (the export writes missing texts as empty), left as they are
 * @param unknownKeys keys that do not exist, ignored
 */
public record ImportResult(int changed, int unchanged, int skipped, int unknownKeys) {
}
