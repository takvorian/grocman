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

    /** Language used when the requested language or a key is not available. */
    Locale FALLBACK_LOCALE = Locale.ENGLISH;

    /**
     * Returns the text for {@code key} in the language of {@code locale}, falling back to English and, if the key is
     * unknown, to the key itself. Placeholders {@code {0}}, {@code {1}} … are replaced by {@code args}.
     */
    String resolve(String key, Locale locale, Object... args);

    /**
     * The languages texts exist in (language only, e.g. {@code en}, {@code de}); always contains
     * {@link #FALLBACK_LOCALE}. The response language is negotiated from {@code Accept-Language} against this set.
     * Called on every request: implementations backed by the database must cache the result.
     */
    Set<Locale> supportedLocales();
}
