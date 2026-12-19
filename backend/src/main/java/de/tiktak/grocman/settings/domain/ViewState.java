package de.tiktak.grocman.settings.domain;

/**
 * Remembered state of one view of the signed-in user (FM-SET "gemerkte Filter und Spalten", Q-UX-2).
 *
 * @param viewKey the key the client chose for the view
 * @param content the JSON document as stored (compact)
 * @param version version of the stored row (API-C-6)
 */
public record ViewState(String viewKey, String content, long version) {
}
