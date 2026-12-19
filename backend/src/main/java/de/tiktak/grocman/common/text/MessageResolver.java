package de.tiktak.grocman.common.text;

import java.util.Locale;
import java.util.Set;

/**
 * Resolves server texts ({@code server.*} keys, Q-I18N) in a language, with English as fallback.
 *
 * <p>The default bean ({@link PropertiesMessageResolver}) reads the shipped property files; the i18n module replaces
 * it with a database-backed implementation by declaring its own bean of this type.
 */
public interface MessageResolver {

    /** Language used when a key has no text in the requested language (per key, Q-I18N-5). */
    Locale FALLBACK_LOCALE = Locale.ENGLISH;

    /**
     * Returns the text for {@code key} in the language of {@code locale} (exact language and region, then the base
     * language), falling back to English and, if the key is unknown, to the key itself. Placeholders {@code {0}},
     * {@code {1}} … are replaced literally by {@code args} ({@link TextPattern}).
     */
    String resolve(String key, Locale locale, Object... args);

    /**
     * The languages texts exist in, as language with optional region ({@code en}, {@code de}, {@code pt-BR},
     * {@link LanguageCode}); always contains {@link #FALLBACK_LOCALE}. The response language is negotiated from
     * {@code Accept-Language} against this set. Called on every request: implementations backed by the database must
     * cache the result.
     */
    Set<Locale> supportedLocales();

    /**
     * The response language when {@code Accept-Language} is missing or matches none of {@link #supportedLocales()}
     * (API-C-5): the default language of the installation if it is active, else English. Always one of
     * {@link #supportedLocales()}. Called on every request, like {@link #supportedLocales()}.
     */
    Locale defaultLocale();
}
