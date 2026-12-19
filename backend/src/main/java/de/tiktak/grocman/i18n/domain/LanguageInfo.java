package de.tiktak.grocman.i18n.domain;

/** A language as shown to clients (W25.3, sign-in page). */
public record LanguageInfo(String code, String name, boolean active, boolean defaultLanguage, long version) {

    static LanguageInfo of(Language language) {
        return new LanguageInfo(language.getCode(), language.getName(), language.isActive(),
                language.isDefaultLanguage(), language.getVersion());
    }
}
