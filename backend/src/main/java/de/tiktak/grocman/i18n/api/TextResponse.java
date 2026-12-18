package de.tiktak.grocman.i18n.api;

import de.tiktak.grocman.i18n.domain.TextStatus;
import org.jspecify.annotations.Nullable;

/**
 * A text of a key in a language (W25.1, W25.2).
 *
 * @param text the current text; {@code null} when missing (the clients show the English text)
 * @param status default, modified or missing
 * @param version for optimistic locking (API-C-6); {@code null} when missing
 * @param defaultText the shipped default; {@code null} when none is shipped for this language
 */
public record TextResponse(String key, String language, @Nullable String text, TextStatus status,
        @Nullable Long version, @Nullable String defaultText) {
}
