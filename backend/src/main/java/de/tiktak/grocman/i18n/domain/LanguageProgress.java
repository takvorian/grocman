package de.tiktak.grocman.i18n.domain;

/**
 * Translation progress of a language (W25.3).
 *
 * @param translated keys with a text in this language
 * @param total all keys (those with an English text)
 * @param percent {@code translated / total} in whole percent, rounded down: 100 only when nothing is missing
 */
public record LanguageProgress(String code, long translated, long total, int percent) {

    private static final int HUNDRED = 100;

    static LanguageProgress of(String code, long translated, long total) {
        int percent = total == 0 ? HUNDRED : (int) (translated * HUNDRED / total);
        return new LanguageProgress(code, translated, total, percent);
    }
}
