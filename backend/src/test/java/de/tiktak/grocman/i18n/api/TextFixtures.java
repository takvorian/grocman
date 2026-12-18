package de.tiktak.grocman.i18n.api;

import de.tiktak.grocman.i18n.domain.DatabaseMessageResolver;
import de.tiktak.grocman.i18n.domain.ShippedTextSynchronizer;
import de.tiktak.grocman.i18n.domain.ShippedTexts;
import de.tiktak.grocman.i18n.domain.UiText;
import de.tiktak.grocman.i18n.persistence.LanguageRepository;
import de.tiktak.grocman.i18n.persistence.UiTextRepository;
import java.util.List;
import org.springframework.boot.test.context.TestComponent;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Puts the shared test database back into its shipped state after a test of the i18n module changed texts or
 * languages: tests share one database per JVM (and other contexts read it at their start).
 * The keys of {@code i18n/i18ntest_*.properties} are reserved for these tests.
 */
@TestComponent
public class TextFixtures {

    /** Keys the i18n tests may change: the test file, the test rule of {@code TestItemController} and one field text. */
    static final List<String> TEST_KEY_PREFIXES = List.of("web.login.testTitle", "web.i18nTest.",
            "android.login.testTitle", "android.i18nTest.", "common.app.testName", "common.i18nTest.",
            "server.i18nTest.", "server.error.TEST_RULE", "server.validation.TEXT_KEY_UNKNOWN");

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

    private static boolean isTestKey(UiText text) {
        return TEST_KEY_PREFIXES.stream().anyMatch(text.getTextKey()::startsWith);
    }
}
