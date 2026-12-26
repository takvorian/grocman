package de.tiktak.grocman.i18n.api;

/**
 * A language as everybody sees it (API-BASE {@code /i18n/languages}, sign-in page): no version, the maintenance view is
 * {@link LanguageDetailsResponse}.
 *
 * @param code BCP-47 code: language and optional region, e.g. {@code de}, {@code pt-BR}
 * @param name name of the language (data, not translated)
 * @param active offered to users; the public list has active languages only
 * @param defaultLanguage the default language of the installation (exactly one)
 * @param shipped the application ships texts in it (English among them): it cannot be deleted (422 LANGUAGE_SHIPPED)
 */
public record LanguageResponse(String code, String name, Boolean active, Boolean defaultLanguage, Boolean shipped) {
}
