package de.tiktak.grocman.i18n.api;

/**
 * A language (API-BASE {@code /i18n/languages}, W25.3).
 *
 * @param code BCP-47 code: language and optional region, e.g. {@code de}, {@code pt-BR}
 * @param name name of the language (data, not translated)
 * @param active offered to users; inactive languages are neither negotiated nor delivered
 * @param defaultLanguage the default language of the installation (exactly one)
 * @param version for optimistic locking (API-C-6)
 */
public record LanguageResponse(String code, String name, Boolean active, Boolean defaultLanguage, Long version) {
}
