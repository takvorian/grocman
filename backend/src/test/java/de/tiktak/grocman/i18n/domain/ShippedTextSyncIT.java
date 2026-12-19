package de.tiktak.grocman.i18n.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.tiktak.grocman.common.text.LanguageCode;
import de.tiktak.grocman.common.text.ShippedTexts;
import de.tiktak.grocman.i18n.api.TextFixtures;
import de.tiktak.grocman.i18n.persistence.LanguageRepository;
import de.tiktak.grocman.i18n.persistence.UiTextRepository;
import de.tiktak.grocman.testsupport.IntegrationTest;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Q-I18N-2: the start-up sync of the shipped texts against the database. Each test syncs a modified copy of the shipped
 * files and restores the shipped state afterwards.
 */
@IntegrationTest
@Import(TextFixtures.class)
@ExtendWith(OutputCaptureExtension.class)
class ShippedTextSyncIT {

    private static final Logger LOG = LoggerFactory.getLogger(ShippedTextSyncIT.class);
    private static final String NEW_LANGUAGE = "xj";
    private static final String ADDED = "web.i18nTest.added";
    private static final String PLAIN = "web.i18nTest.plain";
    private static final String CHILL = "web.i18nTest.chill";
    private static final String SHARED = "common.i18nTest.shared";
    private static final String LABEL = "android.i18nTest.label";

    @Autowired
    private ShippedTextSynchronizer synchronizer;
    @Autowired
    private UiTextRepository texts;
    @Autowired
    private LanguageRepository languages;
    @Autowired
    private DatabaseMessageResolver resolver;
    @Autowired
    private TextFixtures fixtures;
    @Autowired
    private TransactionTemplate transaction;

    @AfterEach
    void restore() {
        fixtures.restore(NEW_LANGUAGE);
    }

    @Test // Q-I18N-2: a restart without changes reads and writes nothing
    void restartWithoutChanges_writesNothing() {
        Map<Long, Long> textVersions = textVersions();
        Map<Long, Long> languageVersions = languages.findAll().stream()
                .collect(Collectors.toMap(Language::getId, Language::getVersion));

        long start = System.nanoTime();
        ShippedTextSynchronizer.Report report = synchronizer.synchronize(ShippedTexts.fromClasspath());
        LOG.info("Sync without changes of {} texts took {} ms", textVersions.size(),
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start));

        assertThat(report.changedNothing()).as(report.toString()).isTrue();
        assertThat(textVersions()).isEqualTo(textVersions);
        assertThat(languages.findAll().stream().collect(Collectors.toMap(Language::getId, Language::getVersion)))
                .isEqualTo(languageVersions);
    }

    /**
     * Q-I18N-2: missing rows (as on a fresh database) get their shipped text. Only the rows of the test files are
     * deleted, in every language: texts other tests rely on stay untouched (review H10). The fresh database itself is
     * covered by every test JVM, which starts on an empty schema, and by {@code TextRefreshPoolTest}.
     */
    @Test
    void missingTexts_getTheirShippedText() {
        List<UiText> testTexts = texts.findAllWithLanguage().stream().filter(TextFixtures::isTestKey).toList();
        assertThat(testTexts).hasSizeGreaterThan(TextFixtures.TEST_KEYS.size());
        long total = texts.count();
        transaction.executeWithoutResult(status -> texts.deleteAll(testTexts));
        ShippedTexts shipped = ShippedTexts.fromClasspath();

        long start = System.nanoTime();
        ShippedTextSynchronizer.Report report = synchronizer.synchronize(shipped);
        LOG.info("Sync adding {} texts took {} ms", testTexts.size(),
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start));
        resolver.refresh();

        assertThat(report).isEqualTo(new ShippedTextSynchronizer.Report(0, testTexts.size(), 0, 0));
        assertThat(texts.count()).isEqualTo(total);
        assertThat(resolver.resolve(CHILL, Locale.GERMAN)).isEqualTo(shipped.text("de", CHILL).orElseThrow());
    }

    @Test // Q-I18N-2: new keys, changed defaults, modified texts kept, removed keys and texts
    void changedFiles_areApplied_modifiedTextsKept(CapturedOutput output) {
        modify(CHILL, "de", "Kühl ab (eigen)");
        modify(SHARED, "de", "Gemeinsam (eigen)");
        Map<String, Map<String, String>> files = shippedCopy();
        files.get("en").put(ADDED, "Added");
        files.get("de").put(ADDED, "Hinzugefügt");
        files.get("en").put(PLAIN, "Plain text v2");
        files.get("de").put(CHILL, "Kühlen ab v2");
        files.get("en").remove(SHARED);
        files.get("de").remove(SHARED);
        files.get("de").remove(LABEL);

        ShippedTextSynchronizer.Report report = synchronizer.synchronize(new ShippedTexts(files));

        assertThat(report).isEqualTo(new ShippedTextSynchronizer.Report(0, 2, 2, 3));
        assertThat(text(ADDED, "de")).map(UiText::getContent).contains("Hinzugefügt");
        assertThat(text(PLAIN, "en")).hasValueSatisfying(plain -> {
            assertThat(plain.getContent()).isEqualTo("Plain text v2");
            assertThat(plain.isModified()).isFalse();
        });
        assertThat(text(CHILL, "de")).hasValueSatisfying(chill -> {
            assertThat(chill.getContent()).isEqualTo("Kühl ab (eigen)");
            assertThat(chill.getDefaultContent()).isEqualTo("Kühlen ab v2");
            assertThat(chill.isModified()).isTrue();
        });
        assertThat(text(SHARED, "en")).isEmpty();
        assertThat(text(SHARED, "de")).isEmpty();
        assertThat(text(LABEL, "de")).isEmpty();
        assertThat(text(LABEL, "en")).isPresent();
        // Q-NF-4 (review L2): key and language only, never the content
        assertThat(output.getOut()).contains("WARN").contains(SHARED).doesNotContain("Gemeinsam (eigen)");

        assertThat(synchronizer.synchronize(new ShippedTexts(files)).changedNothing()).as("idempotent").isTrue();
    }

    @Test // Q-I18N-2: a new language file creates the language, active, named in itself
    void newLanguageFile_createsTheLanguage() {
        Map<String, Map<String, String>> files = shippedCopy();
        files.put(NEW_LANGUAGE, new HashMap<>(Map.of(PLAIN, "Xj plain")));

        ShippedTextSynchronizer.Report report = synchronizer.synchronize(new ShippedTexts(files));

        assertThat(report).isEqualTo(new ShippedTextSynchronizer.Report(1, 1, 0, 0));
        Language language = languages.findByCode(NEW_LANGUAGE).orElseThrow();
        assertThat(language.isActive()).isTrue();
        assertThat(language.isDefaultLanguage()).isFalse();
        assertThat(language.getName()).isEqualTo(LanguageCode.nativeName(NEW_LANGUAGE));
        assertThat(text(PLAIN, NEW_LANGUAGE)).map(UiText::isModified).contains(false);
    }

    @Test // Q-I18N-2: without default language the installation language becomes it
    void missingDefaultLanguage_isTheInstallationLanguage() {
        transaction.executeWithoutResult(status -> languages.findByCode(LanguageCode.FALLBACK).orElseThrow()
                .setDefaultLanguage(false));
        synchronizer.synchronize(ShippedTexts.fromClasspath());
        assertThat(languages.findByCode(LanguageCode.FALLBACK).orElseThrow().isDefaultLanguage()).isTrue();
    }

    @Test // Q-I18N-2: two instances starting at once: serialised by the row lock, each text once
    void concurrentSyncs_addEachTextOnce() throws Exception {
        Map<String, Map<String, String>> files = shippedCopy();
        files.get("en").put(ADDED, "Added");
        files.get("de").put(ADDED, "Hinzugefügt");
        ShippedTexts shipped = new ShippedTexts(files);
        CountDownLatch start = new CountDownLatch(1);
        Callable<ShippedTextSynchronizer.Report> sync = () -> {
            start.await();
            return synchronizer.synchronize(shipped);
        };
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            List<Future<ShippedTextSynchronizer.Report>> results = List.of(executor.submit(sync), executor.submit(sync));
            start.countDown();
            int added = 0;
            for (Future<ShippedTextSynchronizer.Report> result : results) {
                added += result.get(1, TimeUnit.MINUTES).textsAdded();
            }
            assertThat(added).isEqualTo(2);
        } finally {
            executor.shutdownNow();
        }
        assertThat(texts.findAllWithLanguage().stream().filter(text -> text.getTextKey().equals(ADDED))).hasSize(2);
    }

    private Map<String, Map<String, String>> shippedCopy() {
        Map<String, Map<String, String>> copy = new HashMap<>();
        ShippedTexts.fromClasspath().textsByLanguage().forEach((language, byKey) -> copy.put(language,
                new HashMap<>(byKey)));
        return copy;
    }

    private void modify(String key, String language, String content) {
        transaction.executeWithoutResult(status -> texts.findAllWithLanguage().stream()
                .filter(text -> text.getTextKey().equals(key) && text.getLanguage().getCode().equals(language))
                .forEach(text -> text.enter(content)));
    }

    private Optional<UiText> text(String key, String language) {
        return texts.findAllWithLanguage().stream()
                .filter(text -> text.getTextKey().equals(key) && text.getLanguage().getCode().equals(language))
                .findFirst();
    }

    private Map<Long, Long> textVersions() {
        return texts.findAll().stream().collect(Collectors.toMap(UiText::getId, UiText::getVersion));
    }
}
