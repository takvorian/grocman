package de.tiktak.grocman.i18n.domain;

import de.tiktak.grocman.common.text.LanguageCode;
import org.jspecify.annotations.Nullable;

/**
 * A text to save (W25.1).
 *
 * @param language language code in any case; stored canonically ({@code DE} → {@code de})
 * @param version the version read, {@code null} when the text is missing and is created
 */
public record TextChange(String key, String language, String text, @Nullable Long version) {

    public TextChange {
        language = LanguageCode.canonicalOrUnchanged(language);
    }
}
