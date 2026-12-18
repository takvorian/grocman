package de.tiktak.grocman.common.text;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/**
 * Q-I18N-8 groundwork: every {@code i18n/<module>_en.properties} has a {@code _de} twin with the same keys, and every
 * text has the same placeholders in both languages.
 */
class MessageBundleConsistencyTest {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\d+}");
    private final PathMatchingResourcePatternResolver resources = new PathMatchingResourcePatternResolver();

    @Test
    void everyEnglishFile_hasGermanTwinWithSameKeysAndPlaceholders() throws IOException {
        Resource[] englishFiles = resources.getResources("classpath*:i18n/*_en.properties");
        assertThat(englishFiles).as("no text files found").isNotEmpty();
        for (Resource english : englishFiles) {
            Resource german = english.createRelative(english.getFilename().replace("_en.", "_de."));
            assertThat(german.exists()).as("German twin of %s", english.getFilename()).isTrue();
            assertSameKeysAndPlaceholders(english.getFilename(), PropertiesMessageResolver.read(english),
                    PropertiesMessageResolver.read(german));
        }
    }

    @Test
    void everyGermanFile_hasEnglishTwin() throws IOException {
        for (Resource german : resources.getResources("classpath*:i18n/*_de.properties")) {
            Resource english = german.createRelative(german.getFilename().replace("_de.", "_en."));
            assertThat(english.exists()).as("English twin of %s", german.getFilename()).isTrue();
        }
    }

    private static void assertSameKeysAndPlaceholders(String file, Map<String, String> english,
            Map<String, String> german) {
        assertThat(new TreeSet<>(german.keySet())).as("keys of %s and its German twin", file)
                .isEqualTo(new TreeSet<>(english.keySet()));
        english.forEach((key, text) -> assertThat(placeholders(german.get(key)))
                .as("placeholders of %s in %s", key, file).isEqualTo(placeholders(text)));
    }

    private static Set<String> placeholders(String text) {
        Set<String> result = new TreeSet<>();
        Matcher matcher = PLACEHOLDER.matcher(text);
        while (matcher.find()) {
            result.add(matcher.group());
        }
        return result;
    }
}
