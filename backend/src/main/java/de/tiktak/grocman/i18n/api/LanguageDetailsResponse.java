package de.tiktak.grocman.i18n.api;

/**
 * A language for maintenance (W25.3).
 *
 * @param code BCP-47 code: language and optional region, e.g. {@code de}, {@code pt-BR}
 * @param name name of the language (data, not translated)
 * @param active offered to users; inactive languages are neither negotiated nor delivered
 * @param defaultLanguage the default language of the installation (exactly one)
 * @param shipped the application ships texts in it (English among them): it cannot be deleted (422 LANGUAGE_SHIPPED),
 *     M1-B0 (15); a language can be deleted when it is neither shipped nor the default language
 * @param version for optimistic locking (API-C-6)
 */
public record LanguageDetailsResponse(String code, String name, Boolean active, Boolean defaultLanguage,
        Boolean shipped, Long version) {
}
