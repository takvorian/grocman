package de.tiktak.grocman.settings.domain;

import org.jspecify.annotations.Nullable;

/**
 * Remembered state of one view of the signed-in user (FM-SET "gemerkte Filter und Spalten", Q-UX-2).
 *
 * @param viewKey the key the client chose for the view
 * @param content the JSON document as stored (compact); {@code null} when nothing is stored
 * @param version version of the stored row (API-C-6); {@code null} when nothing is stored
 */
public record ViewState(String viewKey, @Nullable String content, @Nullable Long version) {

    /** Nothing stored for the view (never, or forgotten). */
    public static ViewState notStored(String viewKey) {
        return new ViewState(viewKey, null, null);
    }
}
