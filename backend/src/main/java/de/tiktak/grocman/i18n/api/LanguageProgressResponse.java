package de.tiktak.grocman.i18n.api;

/**
 * Translation progress of a language (W25.3).
 *
 * @param translated keys with a text in this language
 * @param total all keys
 * @param percent whole percent, rounded down
 */
public record LanguageProgressResponse(String code, Long translated, Long total, Integer percent) {
}
