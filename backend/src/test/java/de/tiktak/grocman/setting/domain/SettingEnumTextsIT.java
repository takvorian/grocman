package de.tiktak.grocman.setting.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.text.ShippedTexts;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * M1-B0 (12), Q-I18N-8, FM-SET: every enum a setting uses (ENUM, ENUM_SET, global or per user) has the labels
 * {@code common.enum.<EnumName>.<VALUE>} of all its values in English and German, and the web app declares the enum
 * with exactly these values in {@code DECLARED_ENUMS} ({@code web/src/shared/i18n/dynamicKeys.ts}), so that its
 * settings pages label every value. The web's key-consistency test reads the backend's text files the same way.
 */
@IntegrationTest
class SettingEnumTextsIT {

    private static final List<String> LANGUAGES = List.of("en", "de");
    private static final Path DYNAMIC_KEYS = Path.of("..", "web", "src", "shared", "i18n", "dynamicKeys.ts");
    private static final Pattern DECLARED_ENUMS = Pattern.compile(
            "export const DECLARED_ENUMS = \\{(.*?)\\n} as const", Pattern.DOTALL);
    private static final Pattern STRING = Pattern.compile("'([A-Z0-9_]+)'");

    @Autowired
    private SettingRegistry registry;

    @Test
    void everyEnumOfASetting_hasItsLabels_andIsDeclaredByTheWeb() throws IOException {
        List<SettingCodec<?>> enumCodecs = Stream.of(SettingScope.values()).flatMap(scope -> registry.ofScope(scope)
                .stream()).<SettingCodec<?>>map(SettingDefinition::codec).filter(codec -> codec.enumName() != null)
                .toList();
        assertThat(enumCodecs).extracting(SettingCodec::enumName).contains("DayOfWeek", "ColorScheme");

        ShippedTexts texts = ShippedTexts.fromClasspath();
        String webDeclarations = declaredEnums(Files.readString(DYNAMIC_KEYS, StandardCharsets.UTF_8));
        List<String> problems = new ArrayList<>();
        for (SettingCodec<?> codec : enumCodecs) {
            String enumName = codec.enumName();
            for (String value : codec.allowedValues()) {
                String key = "common.enum." + enumName + "." + value;
                LANGUAGES.stream().filter(language -> texts.text(language, key).isEmpty())
                        .forEach(language -> problems.add(language + ": " + key));
            }
            Optional<List<String>> declared = webValues(webDeclarations, enumName);
            if (declared.isEmpty()) {
                problems.add("web: " + enumName + " is not declared inline in DECLARED_ENUMS");
            } else if (!declared.get().equals(codec.allowedValues())) {
                problems.add("web: DECLARED_ENUMS." + enumName + " is " + declared.get() + ", the setting offers "
                        + codec.allowedValues());
            }
        }
        assertThat(problems).isEmpty();
    }

    private static String declaredEnums(String source) {
        Matcher block = DECLARED_ENUMS.matcher(source);
        assertThat(block.find()).as("DECLARED_ENUMS in " + DYNAMIC_KEYS).isTrue();
        return block.group(1);
    }

    /** The values of an entry {@code Name: ['A', 'B']} of the block, in their order. */
    private static Optional<List<String>> webValues(String declarations, String enumName) {
        Matcher entry = Pattern.compile("\\n\\s*" + enumName + ": \\[([^\\]]*)]").matcher(declarations);
        if (!entry.find()) {
            return Optional.empty();
        }
        return Optional.of(STRING.matcher(entry.group(1)).results().map(result -> result.group(1)).toList());
    }
}
