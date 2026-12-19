package de.tiktak.grocman.common.text;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** W25.3, Q-I18N-5: language codes are a language with optional region, stored in canonical case. */
class LanguageCodeTest {

    @ParameterizedTest
    @CsvSource({"en,en", "DE,de", " de ,de", "pt-br,pt-BR", "PT-BR,pt-BR", "es-419,es-419", "fil,fil"})
    void canonical_acceptsLanguageAndRegionInAnyCase(String input, String expected) {
        assertThat(LanguageCode.canonical(input)).contains(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "e", "engl", "de_DE", "zh-Hant", "de-1996", "de-DE-x", "d1", "pt-B", "texts"})
    void canonical_rejectsEverythingElse(String input) {
        assertThat(LanguageCode.canonical(input)).isEmpty();
    }

    @ParameterizedTest // Q-I18N-7: a configured installation language may be any BCP-47 tag
    @CsvSource({"de,de", "de-DE-1996,de-DE", "zh-Hant-TW,zh-TW", "sr-Latn,sr", "EN-gb,en-GB"})
    void fromLanguageTag_reducesToLanguageAndRegion(String tag, String expected) {
        assertThat(LanguageCode.fromLanguageTag(tag)).contains(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "1x", "x-private"})
    void fromLanguageTag_withoutLanguage_isEmpty(String tag) {
        assertThat(LanguageCode.fromLanguageTag(tag)).isEmpty();
    }

    @Test
    void baseLanguage_dropsTheRegion() {
        assertThat(LanguageCode.baseLanguage("pt-BR")).isEqualTo("pt");
        assertThat(LanguageCode.baseLanguage("de")).isEqualTo("de");
    }

    @Test
    void nativeName_isTheCapitalisedNameInTheLanguageItself() {
        assertThat(LanguageCode.nativeName("de")).isEqualTo("Deutsch");
        assertThat(LanguageCode.nativeName("en")).isEqualTo("English");
        assertThat(LanguageCode.nativeName("fr")).isEqualTo("Français");
        assertThat(LanguageCode.nativeName("pt-BR")).startsWith("Português");
    }

    @Test
    void nativeName_ofAnUnknownLanguage_isTheCode() {
        assertThat(LanguageCode.nativeName("xq")).isEqualTo("xq");
    }
}
