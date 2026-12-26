package de.tiktak.grocman.i18n.domain;

/**
 * A language as shown to clients (W25.3, sign-in page).
 *
 * @param shipped the application ships texts in it (English among them): it cannot be deleted (M1-B0 (15))
 */
public record LanguageInfo(String code, String name, boolean active, boolean defaultLanguage, boolean shipped,
        long version) {

    static LanguageInfo of(Language language, boolean shipped) {
        return new LanguageInfo(language.getCode(), language.getName(), language.isActive(),
                language.isDefaultLanguage(), shipped, language.getVersion());
    }
}
