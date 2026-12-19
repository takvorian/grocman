package de.tiktak.grocman.common.text;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import org.junit.jupiter.api.Test;

/** Default server texts from the property files: language, English fallback, placeholders. */
class PropertiesMessageResolverTest {

    private static final String KEY = "server.error.TEST_RULE";
    private final MessageResolver resolver = new PropertiesMessageResolver();

    @Test
    void resolvesInRequestedLanguage() {
        assertThat(resolver.resolve(KEY, Locale.GERMANY, "R1", "x")).isEqualTo("Regel R1 verbietet das für x.");
        assertThat(resolver.resolve(KEY, Locale.ENGLISH, "R1", "x")).isEqualTo("Rule R1 forbids this for x.");
    }

    @Test
    void fallsBackToEnglishThenToKey() {
        assertThat(resolver.resolve(KEY, Locale.FRENCH, "R1", "x")).isEqualTo("Rule R1 forbids this for x.");
        assertThat(resolver.resolve("server.error.UNKNOWN", Locale.GERMAN)).isEqualTo("server.error.UNKNOWN");
    }

    @Test // F5: the negotiable languages come from the text files
    void supportedLocales_areTheLanguagesOfTheFiles() {
        assertThat(resolver.supportedLocales()).containsExactlyInAnyOrder(Locale.ENGLISH, Locale.GERMAN);
    }

    @Test // API-C-5: without the i18n module the default language is English; regional tags use the base language
    void defaultLocale_isEnglish_andRegionsFallBackToTheirLanguage() {
        assertThat(resolver.defaultLocale()).isEqualTo(Locale.ENGLISH);
        assertThat(resolver.resolve(KEY, Locale.forLanguageTag("de-AT"), "R1", "x"))
                .isEqualTo("Regel R1 verbietet das für x.");
    }

    @Test
    void placeholdersAreReplacedLiterally() {
        assertThat(resolver.resolve(KEY, Locale.ENGLISH, "$1 {0}", null)).isEqualTo("Rule $1 {0} forbids this for null.");
        assertThat(resolver.resolve(KEY, Locale.ENGLISH, "only")).isEqualTo("Rule only forbids this for {1}.");
    }
}
