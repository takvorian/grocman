package de.tiktak.grocman.i18n.api;

import de.tiktak.grocman.common.text.ShippedTexts;
import de.tiktak.grocman.i18n.domain.DatabaseMessageResolver;
import de.tiktak.grocman.i18n.domain.ShippedTextSynchronizer;
import de.tiktak.grocman.i18n.domain.UiText;
import de.tiktak.grocman.i18n.persistence.LanguageRepository;
import de.tiktak.grocman.i18n.persistence.UiTextRepository;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Puts the shared test database back into its shipped state after a test of the i18n module changed texts or
 * languages: tests share one database per JVM (and other contexts read it at their start).
 *
 * <p>Tests change only the keys of the text files of the test sources ({@code i18n/i18ntest_*.properties} of the i18n
 * module, {@code i18n/test_*.properties} with {@code server.error.TEST_RULE} of {@code TestItemController}); these are
 * exactly the keys restored here.
 */
@TestComponent
public class TextFixtures {

    /** The text files of the test sources. */
    static final List<String> TEST_FILES = List.of("classpath*:i18n/i18ntest_*.properties",
            "classpath*:i18n/test_*.properties");

    /** Every key of the test files. */
    public static final Set<String> TEST_KEYS = testKeys();

    private final UiTextRepository texts;
    private final LanguageRepository languages;
    private final ShippedTextSynchronizer synchronizer;
    private final DatabaseMessageResolver resolver;
    private final TransactionTemplate transaction;

    public TextFixtures(UiTextRepository texts, LanguageRepository languages, ShippedTextSynchronizer synchronizer,
            DatabaseMessageResolver resolver, TransactionTemplate transaction) {
        this.texts = texts;
        this.languages = languages;
        this.synchronizer = synchronizer;
        this.resolver = resolver;
        this.transaction = transaction;
    }

    /** Removes the given languages (with their texts) and every text of the test keys, then syncs and refreshes. */
    public void restore(String... languageCodes) {
        transaction.executeWithoutResult(status -> {
            for (String code : languageCodes) {
                languages.findByCode(code).ifPresent(language -> {
                    texts.deleteByLanguage(language);
                    languages.deleteById(language.getId());
                });
            }
            texts.deleteAll(texts.findAllWithLanguage().stream().filter(TextFixtures::isTestKey).toList());
        });
        synchronizer.synchronize(ShippedTexts.fromClasspath());
        resolver.refresh();
    }

    public static boolean isTestKey(UiText text) {
        return TEST_KEYS.contains(text.getTextKey());
    }

    private static Set<String> testKeys() {
        Set<String> keys = new HashSet<>();
        try {
            for (String pattern : TEST_FILES) {
                for (Resource file : new PathMatchingResourcePatternResolver().getResources(pattern)) {
                    keys.addAll(ShippedTexts.read(file).keySet());
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        if (keys.isEmpty()) {
            throw new IllegalStateException("No test text files " + TEST_FILES);
        }
        return Set.copyOf(keys);
    }
}
