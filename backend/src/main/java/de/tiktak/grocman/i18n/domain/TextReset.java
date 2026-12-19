package de.tiktak.grocman.i18n.domain;

import de.tiktak.grocman.common.text.LanguageCode;

/**
 * A text to reset to its shipped default (W25.2).
 *
 * @param language language code in any case ({@code DE} → {@code de})
 * @param version the version read
 */
public record TextReset(String key, String language, Long version) {

    public TextReset {
        language = LanguageCode.canonicalOrUnchanged(language);
    }
}
