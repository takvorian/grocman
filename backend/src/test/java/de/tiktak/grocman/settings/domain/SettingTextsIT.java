package de.tiktak.grocman.settings.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.text.ShippedTexts;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * FM-SET, Q-I18N-8: every global setting of the application (secrets included) has the texts the web's settings
 * pages show it with: {@code web.settings.<key>.label} and {@code .help} in English and German. A setting without them
 * would not be shown at all (never a raw key). Per-user settings are shown by the profile under its own keys; the
 * test-only definitions of {@code TestSettings} are not part of this context.
 */
@IntegrationTest
class SettingTextsIT {

    private static final List<String> LANGUAGES = List.of("en", "de");
    private static final List<String> TEXTS_OF_A_SETTING = List.of("label", "help");
    private static final String PREFIX = "web.settings.";

    @Autowired
    private SettingRegistry registry;

    @Test
    void everyGlobalSettingHasLabelAndHelpInBothLanguages() {
        List<String> keys = registry.ofScope(SettingScope.GLOBAL).stream().map(SettingDefinition::key).toList();
        assertThat(keys).contains(GeneralSettings.TIME_ZONE.key(), GeneralSettings.CURRENCY.key());
        assertThat(keys).noneMatch(key -> key.startsWith("test."));

        ShippedTexts texts = ShippedTexts.fromClasspath();
        List<String> missing = keys.stream()
                .flatMap(key -> TEXTS_OF_A_SETTING.stream().map(text -> PREFIX + key + "." + text))
                .flatMap(textKey -> LANGUAGES.stream()
                        .flatMap(language -> texts.text(language, textKey).isPresent() ? Stream.empty()
                                : Stream.of(language + ": " + textKey)))
                .toList();
        assertThat(missing).isEmpty();
    }
}
