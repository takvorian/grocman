package de.tiktak.grocman.i18n.domain;

import org.jspecify.annotations.Nullable;

/**
 * One cell of the W25 table: a key in a language.
 *
 * @param text the current text, {@code null} when missing
 * @param version version for optimistic locking (API-C-6), {@code null} when missing
 * @param defaultText the shipped default, {@code null} when none is shipped for this language
 */
public record TextEntry(String key, String language, @Nullable String text, TextStatus status,
        @Nullable Long version, @Nullable String defaultText) {

    static TextEntry of(UiText text) {
        return new TextEntry(text.getTextKey(), text.getLanguage().getCode(), text.getContent(),
                text.isModified() ? TextStatus.MODIFIED : TextStatus.DEFAULT, text.getVersion(),
                text.getDefaultContent());
    }

    static TextEntry missing(String key, String language) {
        return new TextEntry(key, language, null, TextStatus.MISSING, null, null);
    }
}
