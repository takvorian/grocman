package de.tiktak.grocman.i18n.domain;

import org.jspecify.annotations.Nullable;

/**
 * A text to save (W25.1).
 *
 * @param version the version read, {@code null} when the text is missing and is created
 */
public record TextChange(String key, String language, String text, @Nullable Long version) {
}
