package de.tiktak.grocman.common.api;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.text.MessageResolver;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;

/** API-C-5 (review H6): negotiation of the response language from {@code Accept-Language}. */
class AcceptLanguageLocaleResolverTest {

    private static final Set<Locale> SUPPORTED = Set.of(Locale.ENGLISH, Locale.GERMAN,
            Locale.forLanguageTag("pt-PT"), Locale.forLanguageTag("pt-BR"), Locale.forLanguageTag("fr-CA"));

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource(delimiter = '|', value = {
            "de-AT                  | de",
            "fr;q=0.2, de;q=0.9, en;q=0.5 | de",
            "en;q=0.5, de-CH;q=0.6  | de",
            "pt                     | pt-BR",
            "pt-AO                  | pt-BR",
            "fr                     | fr-CA",
            "es, pt-PT;q=0.1        | pt-PT",
            "EN-gb                  | en"})
    void bestMatch_narrowingAndWidening(String header, String expected) {
        assertThat(resolve(header, "de")).isEqualTo(Locale.forLanguageTag(expected));
    }

    @Test // widening prefers the default language among several regions
    void widening_prefersTheDefaultLanguage() {
        assertThat(resolve("pt", "pt-PT")).isEqualTo(Locale.forLanguageTag("pt-PT"));
    }

    @ParameterizedTest(name = "\"{0}\" → default language")
    @CsvSource(delimiter = '|', value = {"''", "'  '", "es", "es, it;q=0.5", "*", "de;q=x", "en;q=0"})
    void noMatch_isTheDefaultLanguage(String header) {
        assertThat(resolve(header, "pt-PT")).isEqualTo(Locale.forLanguageTag("pt-PT"));
    }

    @Test
    void withoutHeader_isTheDefaultLanguage() {
        assertThat(new AcceptLanguageLocaleResolver(new Fixed("de")).resolveLocale(new MockHttpServletRequest()))
                .isEqualTo(Locale.GERMAN);
    }

    private static Locale resolve(String header, String defaultLanguage) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(HttpHeaders.ACCEPT_LANGUAGE, header);
        return new AcceptLanguageLocaleResolver(new Fixed(defaultLanguage)).resolveLocale(request);
    }

    /** Fixed languages; the default is one of them, as {@link MessageResolver#defaultLocale()} guarantees. */
    private record Fixed(String defaultLanguage) implements MessageResolver {

        @Override
        public String resolve(String key, Locale locale, Object... args) {
            return key;
        }

        @Override
        public Set<Locale> supportedLocales() {
            return SUPPORTED;
        }

        @Override
        public Locale defaultLocale() {
            return Locale.forLanguageTag(defaultLanguage);
        }
    }
}
