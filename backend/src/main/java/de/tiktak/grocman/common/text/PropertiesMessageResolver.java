package de.tiktak.grocman.common.text;

import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Default {@link MessageResolver}: the shipped texts ({@link ShippedTexts}, all classpath files
 * {@code i18n/<module>_<language>.properties}, UTF-8). A text is looked up in the exact language, then in its base
 * language, then in English; placeholders are replaced literally ({@link TextPattern}). The default language is
 * English: without the i18n module there is no configured one.
 */
public class PropertiesMessageResolver implements MessageResolver {

    private final ShippedTexts shipped;
    private final Set<Locale> supportedLocales;

    public PropertiesMessageResolver() {
        this.shipped = ShippedTexts.fromClasspath();
        Set<Locale> locales = new HashSet<>(Set.of(FALLBACK_LOCALE));
        shipped.languages().forEach(code -> locales.add(Locale.forLanguageTag(code)));
        this.supportedLocales = Set.copyOf(locales);
    }

    @Override
    public String resolve(String key, Locale locale, Object... args) {
        Optional<String> code = LanguageCode.canonical(locale.toLanguageTag());
        return code.flatMap(exact -> shipped.text(exact, key))
                .or(() -> code.flatMap(exact -> shipped.text(LanguageCode.baseLanguage(exact), key)))
                .or(() -> shipped.text(LanguageCode.FALLBACK, key))
                .map(text -> TextPattern.fill(text, args))
                .orElse(key);
    }

    @Override
    public Set<Locale> supportedLocales() {
        return supportedLocales;
    }

    @Override
    public Locale defaultLocale() {
        return FALLBACK_LOCALE;
    }

    /** The shipped texts of a language, for tests of the files. */
    Map<String, String> texts(String code) {
        return shipped.textsByLanguage().getOrDefault(code, Map.of());
    }
}
