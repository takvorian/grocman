package de.tiktak.grocman.i18n.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.text.LanguageCode;
import de.tiktak.grocman.common.text.PropertiesFormat;
import de.tiktak.grocman.common.text.ShippedTexts;
import de.tiktak.grocman.common.text.TextPattern;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

/**
 * Q-I18N-8 (server part), Q-I18N-2, D1, D2: every shipped text file {@code i18n/<module>_<language>.properties}
 * (main and test resources) is consistent.
 * <ul>
 *   <li>every module has an English and a German file with the same keys, and every other language file of a module
 *       only has keys of its English file;</li>
 *   <li>every text has the placeholders of its English text, is not blank, is a valid pattern ({@link TextPattern})
 *       and fits the column;</li>
 *   <li>keys follow {@code <scope>.<area>.<element>[.<detail>]}: scope {@code web|android|server|common}, camelCase
 *       segments, an UPPER_SNAKE_CASE last segment for codes and enum values, and {@code common.enum.<EnumName>.<VALUE>}
 *       with the Java name of the enum;</li>
 *   <li>a key occurs in one file only, and no two keys differ only in case (MariaDB compares case-insensitively).</li>
 * </ul>
 */
class TextKeyConsistencyTest {

    private static final String SCOPES = "(?:web|android|server|common)";
    private static final String CAMEL = "[a-z][a-zA-Z0-9]*";
    private static final String UPPER_SNAKE = "[A-Z][A-Z0-9]*(?:_[A-Z0-9]+)*";
    /** At least scope, area and element; optional details; codes and enum values as last segment. */
    private static final Pattern KEY = Pattern.compile("^" + SCOPES + "(?:\\." + CAMEL + "){1,}(?:\\." + CAMEL + "|\\."
            + UPPER_SNAKE + ")$");
    /** CLAUDE.md: enum labels are {@code common.enum.<EnumName>.<VALUE>}, the enum's Java name in PascalCase. */
    private static final Pattern ENUM_KEY = Pattern.compile("^common\\.enum\\.[A-Z][a-zA-Z0-9]*\\." + UPPER_SNAKE + "$");
    private static final String ENGLISH = "en";
    private static final String GERMAN = "de";

    /** module → language → key → text. */
    private static final Map<String, Map<String, Map<String, String>>> FILES = new TreeMap<>();

    @BeforeAll
    static void readAllFiles() throws IOException, PropertiesFormat.UnreadableException {
        for (Resource resource : new PathMatchingResourcePatternResolver().getResources(ShippedTexts.LOCATION_PATTERN)) {
            Matcher name = ShippedTexts.FILE_NAME.matcher(String.valueOf(resource.getFilename()));
            assertThat(name.matches()).as("file name %s", resource.getFilename()).isTrue();
            assertThat(LanguageCode.canonical(name.group(2))).as("language of %s", resource.getFilename())
                    .contains(name.group(2));
            FILES.computeIfAbsent(name.group(1), module -> new TreeMap<>()).put(name.group(2),
                    PropertiesFormat.parse(PropertiesFormat.decodeUtf8(resource.getContentAsByteArray())));
        }
        assertThat(FILES).as("modules with texts").containsKeys("common", "security", "i18n", "i18ntest");
    }

    @Test
    void everyModule_hasEnglishAndGermanWithTheSameKeys_otherLanguagesOnlyEnglishKeys() {
        FILES.forEach((module, languages) -> {
            assertThat(languages).as("languages of %s", module).containsKeys(ENGLISH, GERMAN);
            Set<String> english = languages.get(ENGLISH).keySet();
            assertThat(new TreeSet<>(languages.get(GERMAN).keySet())).as("German keys of %s", module)
                    .isEqualTo(new TreeSet<>(english));
            languages.forEach((language, texts) -> assertThat(english).as("keys of %s_%s", module, language)
                    .containsAll(texts.keySet()));
        });
    }

    @Test
    void everyText_hasThePlaceholdersOfEnglish_andIsAValidNonBlankPatternThatFits() {
        List<String> problems = new ArrayList<>();
        FILES.forEach((module, languages) -> languages.forEach((language, texts) -> texts.forEach((key, text) -> {
            String english = languages.get(ENGLISH).get(key);
            if (TextPattern.isBlank(text) || !TextPattern.isValid(text) || text.length() > UiText.CONTENT_MAX_LENGTH
                    || english != null && !TextPattern.placeholders(text).equals(TextPattern.placeholders(english))) {
                problems.add(module + "_" + language + ": " + key);
            }
        })));
        assertThat(problems).as("blank, invalid braces, too long or other placeholders than English").isEmpty();
    }

    @Test
    void everyKey_followsTheNamingPattern() {
        List<String> violations = allKeys().stream()
                .filter(key -> !(key.startsWith("common.enum.") ? ENUM_KEY : KEY).matcher(key).matches()
                        || key.length() > UiText.KEY_MAX_LENGTH)
                .toList();
        assertThat(violations).as("keys breaking <scope>.<area>.<element>[.<detail>]").isEmpty();
    }

    @Test
    void namingPattern_acceptsTheConventionAndRejectsTheRest() {
        assertThat(List.of("web.login.submit", "server.error.VALIDATION_FAILED", "common.role.API_CLIENT",
                "android.stock.chillFrom.label", "web.i18nTest.plain")).allMatch(key -> KEY.matcher(key).matches());
        assertThat(ENUM_KEY.matcher("common.enum.Permission.STOCK_READ").matches()).isTrue();
        assertThat(List.of("web.login", "other.login.submit", "web.Login.submit", "web.login_page.submit",
                "web.login.submit.", "web.LOGIN.submit", "server.error.VALIDATION_FAILED.detail",
                "web..submit")).noneMatch(key -> KEY.matcher(key).matches());
        assertThat(ENUM_KEY.matcher("common.enum.permission.STOCK_READ").matches()).isFalse();
    }

    @Test
    void noKey_inTwoFiles_norTwoKeysDifferingOnlyInCase() {
        Map<String, String> fileOfKey = new HashMap<>();
        Map<String, String> byLowerCase = new HashMap<>();
        List<String> problems = new ArrayList<>();
        FILES.forEach((module, languages) -> languages.get(ENGLISH).keySet().forEach(key -> {
            String previous = fileOfKey.putIfAbsent(key, module);
            if (previous != null) {
                problems.add(key + " in " + previous + " and " + module);
            }
            String sameIgnoringCase = byLowerCase.putIfAbsent(key.toLowerCase(Locale.ROOT), key);
            if (sameIgnoringCase != null && !sameIgnoringCase.equals(key)) {
                problems.add(key + " and " + sameIgnoringCase + " differ only in case");
            }
        }));
        assertThat(problems).isEmpty();
    }

    private static Set<String> allKeys() {
        Set<String> keys = new TreeSet<>();
        FILES.values().forEach(languages -> languages.values().forEach(texts -> keys.addAll(texts.keySet())));
        return keys;
    }
}
