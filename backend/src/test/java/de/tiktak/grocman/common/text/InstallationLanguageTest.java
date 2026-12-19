package de.tiktak.grocman.common.text;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Q-I18N-7: shipped data is named in the installation language. */
class InstallationLanguageTest {

    private static final String KEY = "server.error.TEST_RULE";
    private final MessageResolver resolver = new PropertiesMessageResolver();

    @Test
    void textsComeInTheInstallationLanguage() {
        InstallationLanguage german = new InstallationLanguage(resolver, " de ");

        assertThat(german.locale()).isEqualTo(Locale.GERMAN);
        assertThat(german.text("common.role.HOUSEHOLD")).isEqualTo("Haushalt");
        assertThat(new InstallationLanguage(resolver, "en").text("common.role.HOUSEHOLD")).isEqualTo("Household");
    }

    @Test // Q-I18N-7 (review F2): resolved like the start-up sync: exact language, else its base language
    void regionalTag_isResolvedToAnExistingLanguage() {
        assertThat(new InstallationLanguage(resolver, "de-DE").locale()).isEqualTo(Locale.GERMAN);
        assertThat(new InstallationLanguage(resolver, "de").locale()).isEqualTo(Locale.GERMAN);
        assertThat(new InstallationLanguage(resolver, "en").locale()).isEqualTo(Locale.ENGLISH);
        assertThat(new InstallationLanguage(resolver, "fr-CA").locale()).isEqualTo(Locale.CANADA_FRENCH);
        assertThat(new InstallationLanguage(resolver, "de-DE").text("common.role.HOUSEHOLD")).isEqualTo("Haushalt");
    }

    @Test // like every text: a language without texts falls back to English
    void languageWithoutTexts_fallsBackToEnglish() {
        assertThat(new InstallationLanguage(resolver, "fr").text(KEY)).startsWith("Rule");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  ", "123"})
    void tagWithoutLanguage_isRefused(String tag) {
        assertThatThrownBy(() -> new InstallationLanguage(resolver, tag))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(InstallationLanguage.PROPERTY);
    }
}
