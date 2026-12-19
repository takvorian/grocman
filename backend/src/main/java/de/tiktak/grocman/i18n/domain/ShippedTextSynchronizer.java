package de.tiktak.grocman.i18n.domain;

import de.tiktak.grocman.common.text.InstallationLanguage;
import de.tiktak.grocman.common.text.LanguageCode;
import de.tiktak.grocman.common.text.ShippedTexts;
import de.tiktak.grocman.i18n.persistence.LanguageRepository;
import de.tiktak.grocman.i18n.persistence.UiTextRepository;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Start-up sync of the shipped default texts into {@code ui_text} (Q-I18N-2), in one transaction:
 * <ul>
 *   <li>a shipped language without row in {@code language} is created (active, named in itself);</li>
 *   <li>when no language is the default language, the installation language ({@code GROCMAN_INSTALL_LANGUAGE}) becomes
 *       it: this happens once, on the first start. The tag is resolved by {@link InstallationLanguage#resolve} like
 *       the installation language of the shipped data ({@code de-DE} → the shipped {@code de}); only a language that
 *       neither exists nor has a base language that exists is created;</li>
 *   <li>missing texts are added, unmodified texts follow a changed default, modified texts are kept (only their
 *       remembered default changes, see {@link UiText#followShippedDefault});</li>
 *   <li>a key that no file ships any more is deleted in every language, also where the user modified it: nothing reads
 *       it any more. Each deleted modified text is logged at WARN with key and language, never with its content
 *       (Q-NF-4). An unmodified text whose language no longer ships it is deleted (status "missing").</li>
 * </ul>
 * Idempotent; with nothing to do it reads two tables and writes nothing. Instances that start at the same time are
 * serialised by a row lock on the English language row, which Liquibase creates.
 */
@Service
public class ShippedTextSynchronizer {

    private static final Logger LOG = LoggerFactory.getLogger(ShippedTextSynchronizer.class);

    private final LanguageRepository languages;
    private final UiTextRepository texts;
    private final String installationLanguage;

    ShippedTextSynchronizer(LanguageRepository languages, UiTextRepository texts,
            @Value("${" + InstallationLanguage.PROPERTY + ":" + LanguageCode.FALLBACK + "}")
            String installationLanguage) {
        this.languages = languages;
        this.texts = texts;
        this.installationLanguage = installationLanguage;
    }

    /** What a sync changed. */
    public record Report(int languagesAdded, int textsAdded, int textsUpdated, int textsRemoved) {

        public boolean changedNothing() {
            return languagesAdded + textsAdded + textsUpdated + textsRemoved == 0;
        }
    }

    /**
     * Brings {@code ui_text} in line with {@code shipped}.
     *
     * @throws IllegalStateException when the English language row is missing (Liquibase did not run)
     * @throws IllegalArgumentException when the installation language must become the default language but is not a
     *     language tag
     */
    @Transactional
    public Report synchronize(ShippedTexts shipped) {
        languages.lockByCode(LanguageCode.FALLBACK)
                .orElseThrow(() -> new IllegalStateException("The language " + LanguageCode.FALLBACK + " is missing"));
        Map<String, Language> byCode = new HashMap<>(languages.findAll().stream()
                .collect(Collectors.toMap(Language::getCode, Function.identity())));
        int languagesAdded = addMissingLanguages(shipped.languages(), byCode);
        if (byCode.values().stream().noneMatch(Language::isDefaultLanguage)) {
            languagesAdded += makeInstallationLanguageDefault(byCode);
        }
        Report report = synchronizeTexts(shipped, byCode, languagesAdded);
        LOG.info("Synchronised the shipped texts: {}", report);
        return report;
    }

    private int addMissingLanguages(Set<String> codes, Map<String, Language> byCode) {
        int added = 0;
        for (String code : codes) {
            if (!byCode.containsKey(code)) {
                byCode.put(code, languages.save(new Language(code, LanguageCode.nativeName(code), true)));
                LOG.info("Created the shipped language {}", code);
                added++;
            }
        }
        return added;
    }

    private int makeInstallationLanguageDefault(Map<String, Language> byCode) {
        String code = InstallationLanguage.resolve(installationLanguage, byCode.keySet());
        int added = byCode.containsKey(code) ? 0 : 1;
        Language language = byCode.computeIfAbsent(code,
                missing -> languages.save(new Language(missing, LanguageCode.nativeName(missing), true)));
        language.setActive(true);
        language.setDefaultLanguage(true);
        LOG.info("The installation language {} is the default language", code);
        return added;
    }

    private Report synchronizeTexts(ShippedTexts shipped, Map<String, Language> byCode, int languagesAdded) {
        Set<String> shippedKeys = shipped.keys();
        Set<TextId> existing = new HashSet<>();
        List<UiText> obsolete = new ArrayList<>();
        int updated = 0;
        for (UiText text : texts.findAllWithLanguage()) {
            String code = text.getLanguage().getCode();
            existing.add(new TextId(code, text.getTextKey()));
            if (!shippedKeys.contains(text.getTextKey())) {
                logRemovedModified(text);
                obsolete.add(text);
                continue;
            }
            switch (text.followShippedDefault(shipped.text(code, text.getTextKey()).orElse(null))) {
                case UPDATED -> updated++;
                case OBSOLETE -> obsolete.add(text);
                case UNCHANGED -> { }
            }
        }
        texts.deleteAll(obsolete);
        List<UiText> added = new ArrayList<>();
        shipped.textsByLanguage().forEach((code, byKey) -> byKey.forEach((key, text) -> {
            if (!existing.contains(new TextId(code, key))) {
                added.add(UiText.shipped(key, byCode.get(code), text));
            }
        }));
        texts.saveAll(added);
        return new Report(languagesAdded, added.size(), updated, obsolete.size());
    }

    private record TextId(String language, String key) {
    }

    private static void logRemovedModified(UiText text) {
        if (text.isModified()) {
            LOG.warn("Deleted the modified text of the key {} in {}, which is no longer shipped",
                    text.getTextKey(), text.getLanguage().getCode());
        }
    }
}
