package de.tiktak.grocman.i18n.api;

/**
 * Outcome of an import (W25.4).
 *
 * @param changed texts created or changed
 * @param unchanged texts equal to the current text
 * @param skipped empty texts, left as they are
 * @param unknownKeys keys that do not exist, ignored
 */
public record TextImportResponse(Integer changed, Integer unchanged, Integer skipped, Integer unknownKeys) {
}
